SHELL := /bin/bash
.SHELLFLAGS := -eu -o pipefail -c
.ONESHELL:
.DEFAULT_GOAL := all

PROJECT_DIR := $(abspath $(dir $(lastword $(MAKEFILE_LIST))))
ANDROID_DEV_ROOT ?= /mnt/local2/android-dev
GRADLE_FLAGS ?=
APK_DEST ?= $(HOME)/android-builds/HeliBoard.apk

.PHONY: all app
all: app

app:
	@echo "Building HeliBoard with the local Android toolchain"
	cd "$(PROJECT_DIR)"
	if [[ -z "$${JAVA_HOME:-}" && -x "$(ANDROID_DEV_ROOT)/jdk/bin/java" ]]; then export JAVA_HOME="$(ANDROID_DEV_ROOT)/jdk"; fi
	if [[ -z "$${ANDROID_HOME:-}" && -d "$(ANDROID_DEV_ROOT)/sdk" ]]; then export ANDROID_HOME="$(ANDROID_DEV_ROOT)/sdk"; fi
	if [[ -z "$${GRADLE_USER_HOME:-}" && -d "$(ANDROID_DEV_ROOT)/gradle" ]]; then export GRADLE_USER_HOME="$(ANDROID_DEV_ROOT)/gradle"; fi
	sdk="$${ANDROID_HOME:?Set ANDROID_HOME or ANDROID_DEV_ROOT to an installed Android SDK}"
	export ANDROID_SDK_ROOT="$$sdk"
	python3 tools/fetch-personal-glide.py
	./gradlew $(GRADLE_FLAGS) :app:assembleDebug
	shopt -s nullglob
	apks=(app/build/outputs/apk/debug/*-debug.apk)
	if [[ $${#apks[@]} != 1 ]]; then echo "Expected one debug APK, found $${#apks[@]}" >&2; exit 1; fi
	"$$sdk/build-tools/37.0.0/zipalign" -c -P 16 4 "$${apks[0]}"
	dest="$(APK_DEST)"
	mkdir -p "$$(dirname -- "$$dest")"
	tmp="$$(mktemp -- "$$dest.tmp.XXXXXXXX")"
	trap 'rm -f -- "$$tmp"' EXIT
	install -m 644 "$${apks[0]}" "$$tmp"
	mv -f -- "$$tmp" "$$dest"
	echo "Verified APK: $$dest"
