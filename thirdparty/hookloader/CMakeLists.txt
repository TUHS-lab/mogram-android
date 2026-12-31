cmake_minimum_required(VERSION 3.22.1)
project(hookloader CXX)

find_package(exterahook REQUIRED CONFIG)
find_package(lsplant REQUIRED CONFIG)
find_package(shadowhook REQUIRED CONFIG)

add_library(exterahook SHARED loader.cpp)
target_link_libraries(exterahook
        exterahook::exterahook
        lsplant::lsplant
        lsplant::dex_builder_static
        shadowhook::shadowhook
        log z)
target_link_options(exterahook PRIVATE -Wl,-z,max-page-size=16384)
