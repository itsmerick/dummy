cmake_minimum_required(VERSION 3.22.1)

project("teledrive_uploader")

add_library(
    teledrive_uploader
    SHARED
    teledrive-uploader.cpp
)

find_library(
    log-lib
    log
)

target_link_libraries(
    teledrive_uploader
    ${log-lib}
)
