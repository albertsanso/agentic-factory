# Build an episode of the video podcast. See README.md.
#   make -C docs/video ep01                       # placeholder voices: silent, timed; no key needed
#   make -C docs/video ep01 TTS=gemini            # real voices (GEMINI_API_KEY)
#   make -C docs/video still EP=ep01 FRAME=900    # one frame as PNG, to check a scene

EP ?= ep01
TTS ?= placeholder
FRAME ?= 300
PY := python3 tools
BUILD := build/$(EP)
REMOTION := cd remotion && npx remotion
PUBLIC := --public-dir ../$(BUILD)/public

.PHONY: collect check voice assemble video audio render still studio clean

ep%:
	$(MAKE) render EP=$@

collect:
	$(PY)/collect.py $(EP)

check:
	$(PY)/check_citations.py $(EP)

voice: check
	$(PY)/tts.py $(EP) --provider $(TTS)

assemble: voice
	$(PY)/assemble.py $(EP)

remotion/node_modules:
	cd remotion && npm ci --no-audit --no-fund

video: assemble remotion/node_modules
	$(REMOTION) render Episode ../$(BUILD)/$(EP).mp4 $(PUBLIC) --codec=h264

audio: assemble remotion/node_modules
	$(REMOTION) render Episode ../$(BUILD)/$(EP).mp3 $(PUBLIC) --codec=mp3

render: video audio
	@echo "$(BUILD)/$(EP).mp4, $(EP).mp3 and $(EP).srt are ready"

still: assemble remotion/node_modules
	$(REMOTION) still Episode ../$(BUILD)/frame-$(FRAME).png $(PUBLIC) --frame=$(FRAME)

studio: assemble remotion/node_modules
	$(REMOTION) studio $(PUBLIC)

clean:
	rm -rf $(BUILD)
