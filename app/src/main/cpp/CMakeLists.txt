cmake_minimum_required(VERSION 3.22.1)
project("timespoof_native")

find_package(shadowhook REQUIRED CONFIG)

add_library(timespoof_native SHARED native_hook.cpp)

target_link_libraries(
    timespoof_native
    shadowhook::shadowhook
    log
)
