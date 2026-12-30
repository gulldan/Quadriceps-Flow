LOCAL_PATH := $(call my-dir)

include $(CLEAR_VARS)
LOCAL_MODULE := flow_memory
LOCAL_SRC_FILES := native_heap.c
include $(BUILD_SHARED_LIBRARY)
