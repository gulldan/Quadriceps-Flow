# /// script
# requires-python = ">=3.11,<3.14"
# dependencies = [
#   "gigaam @ git+https://github.com/salute-developers/GigaAM@e9bbf2e773eedd217c6f0d3b89b9728c41332b7d",
#   "torch==2.15.0", "torchaudio==2.11.1", "safetensors", "onnx==1.19.1", "onnxruntime==1.23.2",
# ]
# ///
"""Export the Android GigaAM VAD with 8-bit encoder weights and FP32 inference."""

import json
from pathlib import Path
from tempfile import TemporaryDirectory
from urllib.request import urlopen

import numpy as np
import onnx
import onnxruntime as ort
import torch
from gigaam.vad_utils import GigaAMVAD
from onnx import TensorProto, helper, numpy_helper
from safetensors.torch import load

SOURCE = "https://huggingface.co/ai-sage/GigaAM-v4/resolve/5b81216afa29c8b5a1a3e64c424c8416e18c1e5b"
OUTPUT = (
    Path(__file__).resolve().parents[1] / "app/src/main/assets/gigaam-v4-ctc/vad.onnx"
)


class WaveformVAD(torch.nn.Module):
    def __init__(self, model):
        super().__init__()
        self.model = model
        mel = model.preprocessor.featurizer[0]
        self.register_buffer("window", mel.spectrogram.window)
        self.register_buffer("filters", mel.mel_scale.fb)

    def forward(self, waveform):
        # The real/imaginary pair exports as a standard ONNX STFT.
        spectrum = torch.stft(
            waveform, 320, 160, window=self.window, center=False, return_complex=False
        )
        power = spectrum.square().sum(-1).transpose(1, 2)
        features = (power @ self.filters).clamp(1e-9, 1e9).log().transpose(1, 2)
        lengths = torch._shape_as_tensor(features)[2:3]
        return self.model(features, lengths)[0].sigmoid()


def pack_encoder_weights(path: Path) -> None:
    model = onnx.load(path)
    graph = model.graph
    output_axis = {"Conv": 0, "MatMul": 1}
    weight_axes = {
        node.input[1]: output_axis[node.op_type]
        for node in graph.node
        if node.op_type in output_axis
    }
    unpack_nodes = []
    for weight in list(graph.initializer):
        name = weight.name
        # Keep the frontend mel filters and the small output head in FP32.
        if (
            name not in weight_axes
            or name == "filters"
            or name.startswith("model.head.")
        ):
            continue
        values = numpy_helper.to_array(weight)
        axes = tuple(i for i in range(values.ndim) if i != weight_axes[name])
        scale = np.max(np.abs(values), axis=axes, keepdims=True) / 127
        scale = np.where(scale > 0, scale, np.float32(1))
        quantized = np.clip(np.rint(values / scale), -127, 127).astype(np.int8)
        graph.initializer.remove(weight)
        graph.initializer.extend(
            [
                numpy_helper.from_array(quantized, name + "_int8"),
                numpy_helper.from_array(scale, name + "_scale"),
            ]
        )
        unpack_nodes.extend(
            [
                helper.make_node(
                    "Cast", [name + "_int8"], [name + "_float"], to=TensorProto.FLOAT
                ),
                helper.make_node("Mul", [name + "_float", name + "_scale"], [name]),
            ]
        )
    inference_nodes = list(graph.node)
    graph.ClearField("node")
    graph.node.extend(unpack_nodes + inference_nodes)
    onnx.checker.check_model(model)
    onnx.save(model, path)


def main():
    with urlopen(f"{SOURCE}/vad_config.json") as config:
        model = GigaAMVAD(json.load(config)).eval()
    with urlopen(f"{SOURCE}/vad.safetensors") as weights:
        model.load_state_dict(load(weights.read()))
    # Configure the table after construction to preserve the checkpoint's rotary base.
    model.encoder.pos_emb_max_len = round(model.cfg.vad.window_sec / model.step_sec)
    graph = WaveformVAD(model).eval()
    with TemporaryDirectory(dir=OUTPUT.parent) as staging:
        path = Path(staging) / OUTPUT.name
        with torch.inference_mode(), model.encoder.onnx_export_mode():
            torch.onnx.export(
                graph,
                (torch.zeros(1, 16000),),
                str(path),
                opset_version=17,
                dynamo=False,
                input_names=["waveform"],
                output_names=["speech_probs"],
                dynamic_axes={"waveform": {1: "samples"}, "speech_probs": {0: "steps"}},
            )
        providers = ["CPUExecutionProvider"]
        fp32 = ort.InferenceSession(str(path), providers=providers)
        pack_encoder_weights(path)
        packed = ort.InferenceSession(str(path), providers=providers)
        rng = torch.Generator().manual_seed(42)
        for length in (320, 17123, 160160):
            pcm = torch.randn(length, generator=rng) * 0.1
            inputs = {"waveform": pcm[None].numpy()}
            expected = model.speech_probs(pcm).numpy()
            np.testing.assert_allclose(fp32.run(None, inputs)[0], expected, atol=1e-4)
            np.testing.assert_allclose(
                packed.run(None, inputs)[0], expected, rtol=0, atol=1e-3
            )
        path.replace(OUTPUT)


if __name__ == "__main__":
    main()
