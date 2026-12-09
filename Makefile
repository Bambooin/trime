# SPDX-FileCopyrightText: 2015 - 2026 Rime community
#
# SPDX-License-Identifier: GPL-3.0-or-later

mainDir=app/src/main
resDir=$(mainDir)/res
jniDir=$(mainDir)/jni

ifdef ComSpec
    # Windows
    GRADLEW := gradlew.bat
else
    # Unix-like system
    GRADLEW := ./gradlew
endif


.PHONY: all clean build debug check spotlessCheck spotlessApply clang-format-lint clang-format style-lint \
style-apply patch-apply release install translate ndk android cmake-version reuse-apply reuse-lint cliff cmake-format

all: release

clean:
	rm -rf build app/build app/.cxx/
	$(GRADLEW) clean

build: spotlessCheck clang-format-lint
	$(GRADLEW) build

# Run unit tests and lint
check:
	$(GRADLEW) :app:check

spotlessCheck:
	$(GRADLEW) spotlessCheck

spotlessApply:
	$(GRADLEW) spotlessApply

cmake-format:
	cmake-format -i app/src/main/jni/cmake/*.cmake app/src/main/jni/CMakeLists.txt

cmake-version:
	@sed -n 's/.*DEFAULT_CMAKE = "\([^"]*\)".*/cmake-version=\1/p' build-logic/convention/src/main/kotlin/Versions.kt

# Currently we are using clang-format version 22.1.8
clang-format-lint:
	./script/clang-format.sh -n

clang-format:
	./script/clang-format.sh -i

style-lint: spotlessCheck clang-format-lint

style-apply:
	$(MAKE) spotlessApply
	$(MAKE) clang-format
	$(MAKE) reuse-apply

patch-apply:
	-git apply --directory=$(jniDir)/librime-lua-deps patches/lua.patch

debug: patch-apply
	$(GRADLEW) :app:assembleDebug

# add SPDX license headers to files not covered by REUSE.toml
reuse-apply:
	uvx reuse --root "$(CURDIR)" annotate \
	 --recursive --skip-existing --skip-global --skip-unrecognised \
	 --copyright="2015 - $(shell date +%Y) Rime community" \
	 --license="GPL-3.0-or-later" .
	git clean -fX -- '*.license'
	$(MAKE) reuse-lint

reuse-lint:
	uvx reuse --root "$(CURDIR)" lint

# generate changlog
cliff:
	git-cliff -o CHANGELOG.md

TRANSLATE=$(resDir)/values-zh-rCN/strings.xml
release: patch-apply
	$(GRADLEW) :app:assembleRelease

install: release
	$(GRADLEW) installRelease

$(TRANSLATE): $(resDir)/values-zh-rTW/strings.xml
	@echo "translate traditional to simple Chinese: $@"
	@mkdir -p $(resDir)/values-zh-rCN
	@opencc -c tw2sp -i $< -o $@

translate: $(TRANSLATE)

ndk:
	(cd $(mainDir); ndk-build)

android:
	cmake -Bbuild-$@ -H$(jniDir)\
		-DCMAKE_SYSTEM_NAME=Android \
		-DCMAKE_ANDROID_STL_TYPE=c++_static \
		-DCMAKE_SYSTEM_VERSION=14 \
		-DCMAKE_ANDROID_NDK_TOOLCHAIN_VERSION=clang \
		-DCMAKE_ANDROID_ARCH_ABI=armeabi
	${MAKE} -C build-$@ rime_jni
