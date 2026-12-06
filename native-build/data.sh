#!/bin/bash
cd /work/src
bazelisk build --config release_build //data_manager/oss:mozc_dataset_for_oss --verbose_failures 2>&1 | grep -iE "missing|does not exist|not exist|ERROR" | head -20
