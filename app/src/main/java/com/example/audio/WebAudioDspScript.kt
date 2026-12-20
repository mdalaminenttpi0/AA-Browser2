package com.example.audio

import java.util.Locale

object WebAudioDspScript {

    fun buildConfigJson(config: AudioEffectConfig): String {
        val gains = config.displayedBandGains()
        val freqs = config.bandCount.frequenciesHz
        val freqsJson = freqs.joinToString(separator = ",", prefix = "[", postfix = "]") { it.toString() }
        val gainsJson = gains.joinToString(separator = ",", prefix = "[", postfix = "]") {
            String.format(Locale.US, "%.2f", clampEqDb(it))
        }
        val bassStr = String.format(Locale.US, "%.3f", clampEffectUnit(config.bassBoost))
        val virtStr = String.format(Locale.US, "%.3f", clampEffectUnit(config.virtualizer3D))
        val loudStr = String.format(Locale.US, "%.3f", clampEffectUnit(config.loudnessGain))
        return buildString {
            append('{')
            append("\"enabled\":").append(config.enabled).append(',')
            append("\"bandCount\":").append(config.bandCount.count).append(',')
            append("\"freqs\":").append(freqsJson).append(',')
            append("\"gains\":").append(gainsJson).append(',')
            append("\"bassBoost\":").append(bassStr).append(',')
            append("\"virtualizer3D\":").append(virtStr).append(',')
            append("\"loudnessGain\":").append(loudStr).append(',')
            append("\"reverbRoom\":\"").append(config.reverbRoom.name).append("\",")
            append("\"speakerMask\":").append(config.speakerMask and 0xFF)
            append('}')
        }
    }

    fun buildApplyConfigJs(config: AudioEffectConfig): String {
        val json = buildConfigJson(config)
        return """
            (function() {
                try {
                    if (location.hostname === 'challenges.cloudflare.com' ||
                        location.pathname.indexOf('/cdn-cgi/') === 0 ||
                        location.search.indexOf('__cf_chl_') !== -1 ||
                        !!window._cf_chl_opt ||
                        !!document.getElementById('challenge-form') ||
                        !!document.getElementById('cf-turnstile') ||
                        !!document.getElementById('challenge-stage') ||
                        !!document.querySelector('script[src*="challenges.cloudflare.com"], iframe[src*="challenges.cloudflare.com"]') ||
                        (document.title && (document.title.indexOf('Just a moment') !== -1 || document.title.indexOf('Attention Required') !== -1))
                    ) {
                        return;
                    }
                    var cfg = $json;
                    window.__aaDspCfg = cfg;
                    if (window.__aaDspApply) {
                        window.__aaDspApply(cfg);
                        return;
                    }
                    $ENGINE_INSTALLER_BODY_JS
                    if (window.__aaDspApply) {
                        window.__aaDspApply(cfg);
                    }
                } catch (_) {}
            })();
        """.trimIndent()
    }

    private val ENGINE_INSTALLER_BODY_JS = """
        (function() {
            if (window.__aaDspInstalled) return;
            window.__aaDspInstalled = true;

            var AudioCtx = window.AudioContext || window.webkitAudioContext;
            if (!AudioCtx) return;

            var state = {
                ctx: null,
                graph: null,
                hooked: new WeakSet(),
                hookCount: 0,
                irCache: {},
                resuming: false,
                applyTimer: null
            };

            function clamp(v, lo, hi) {
                return v < lo ? lo : (v > hi ? hi : v);
            }

            function dbToLinear(db) {
                return Math.pow(10, db / 20);
            }

            function reportHookCount() {
                try {
                    if (window.AABrowseBridge && window.AABrowseBridge.onWebAudioActiveCount) {
                        window.AABrowseBridge.onWebAudioActiveCount(state.hookCount);
                    }
                } catch (_) {}
            }

            function isCorsSafeMedia(el) {
                try {
                    if (!el) return false;
                    if (el.srcObject) return true;
                    var src = el.currentSrc || el.src || '';
                    if (!src) return false;
                    if (src.indexOf('blob:') === 0 || src.indexOf('data:') === 0) return true;
                    var parsed = new URL(src, location.href);
                    if (parsed.origin === location.origin) return true;
                    var co = (el.crossOrigin || '').toLowerCase();
                    if (co === 'anonymous' || co === 'use-credentials') return true;
                    var capFn = el.captureStream || el.mozCaptureStream;
                    if (typeof capFn === 'function' && el.readyState >= 2) {
                        var stream = capFn.call(el);
                        if (stream && stream.getTracks) {
                            stream.getTracks().forEach(function(t) { try { t.stop(); } catch (_) {} });
                        }
                        return true;
                    }
                } catch (_) {
                    return false;
                }
                return false;
            }

            function buildRoomImpulse(ctx, roomName) {
                var key = ctx.sampleRate + '_' + roomName;
                if (state.irCache[key]) return state.irCache[key];
                var spec = {
                    SMALL_ROOM: { dur: 0.28, decay: 3.4, preMs: 6, damp: 0.72 },
                    MEDIUM_ROOM: { dur: 0.52, decay: 3.0, preMs: 12, damp: 0.65 },
                    LARGE_ROOM: { dur: 0.88, decay: 2.6, preMs: 22, damp: 0.58 },
                    MEDIUM_HALL: { dur: 1.35, decay: 2.4, preMs: 30, damp: 0.52 },
                    LARGE_HALL: { dur: 2.05, decay: 2.1, preMs: 42, damp: 0.45 },
                    PLATE: { dur: 0.68, decay: 2.8, preMs: 4, damp: 0.86 }
                }[roomName];
                if (!spec) return null;

                var sr = ctx.sampleRate || 48000;
                var len = Math.max(128, Math.floor(sr * spec.dur));
                var preSamples = Math.floor((spec.preMs / 1000) * sr);
                var buf = ctx.createBuffer(2, len, sr);
                for (var ch = 0; ch < 2; ch++) {
                    var data = buf.getChannelData(ch);
                    var lp = 0;
                    var seed = (ch === 0 ? 1337 : 7331);
                    for (var i = 0; i < len; i++) {
                        if (i < preSamples) {
                            data[i] = 0;
                            continue;
                        }
                        seed = (seed * 16807) % 2147483647;
                        var white = ((seed - 1) / 1073741823.5) - 1.0;
                        lp = lp * (1 - spec.damp) + white * spec.damp;
                        var norm = (i - preSamples) / Math.max(1, len - preSamples);
                        var env = Math.pow(1 - norm, spec.decay);
                        data[i] = lp * env;
                    }
                }
                state.irCache[key] = buf;
                return buf;
            }

            function ensureGraph() {
                if (!state.ctx) {
                    state.ctx = new AudioCtx();
                    state.ctx.onstatechange = function() {
                        if (state.ctx && state.ctx.state === 'running') {
                            hookAllMedia();
                        }
                    };
                }
                var ctx = state.ctx;
                if (state.graph) return state.graph;

                var inputNode = ctx.createGain();
                inputNode.channelCount = 2;
                inputNode.channelCountMode = 'explicit';
                inputNode.channelInterpretation = 'speakers';

                var dryBypassGain = ctx.createGain();
                var dspInputGain = ctx.createGain();
                dspInputGain.channelCount = 2;
                dspInputGain.channelCountMode = 'explicit';
                dspInputGain.channelInterpretation = 'speakers';

                // 20-slot Graphic EQ Filter Bank
                var eqFilters = [];
                var prevNode = dspInputGain;
                for (var i = 0; i < 20; i++) {
                    var f = ctx.createBiquadFilter();
                    f.type = 'peaking';
                    f.frequency.value = 1000;
                    f.Q.value = 1.6;
                    f.gain.value = 0;
                    prevNode.connect(f);
                    eqFilters.push(f);
                    prevNode = f;
                }

                // Dual-stage Bass Boost
                var bassLowShelf = ctx.createBiquadFilter();
                bassLowShelf.type = 'lowshelf';
                bassLowShelf.frequency.value = 68;
                bassLowShelf.gain.value = 0;

                var bassKickPeak = ctx.createBiquadFilter();
                bassKickPeak.type = 'peaking';
                bassKickPeak.frequency.value = 105;
                bassKickPeak.Q.value = 0.9;
                bassKickPeak.gain.value = 0;

                var airShelf = ctx.createBiquadFilter();
                airShelf.type = 'highshelf';
                airShelf.frequency.value = 7800;
                airShelf.gain.value = 0;

                prevNode.connect(bassLowShelf);
                bassLowShelf.connect(bassKickPeak);
                bassKickPeak.connect(airShelf);

                // True 3D Surround Matrix (Mid/Side + Binaural Haas + 8-Speaker Stage)
                var splitter = ctx.createChannelSplitter(2);
                airShelf.connect(splitter);

                var midSum = ctx.createGain();
                var midFromL = ctx.createGain();
                var midFromR = ctx.createGain();
                midFromL.gain.value = 0.5;
                midFromR.gain.value = 0.5;
                splitter.connect(midFromL, 0);
                splitter.connect(midFromR, 1);
                midFromL.connect(midSum);
                midFromR.connect(midSum);

                var centerVocalFilter = ctx.createBiquadFilter();
                centerVocalFilter.type = 'peaking';
                centerVocalFilter.frequency.value = 1750;
                centerVocalFilter.Q.value = 0.75;
                centerVocalFilter.gain.value = 0;
                var midOutGain = ctx.createGain();
                midSum.connect(centerVocalFilter);
                centerVocalFilter.connect(midOutGain);

                var sideDiff = ctx.createGain();
                var sideFromL = ctx.createGain();
                var sideFromR = ctx.createGain();
                sideFromL.gain.value = 0.5;
                sideFromR.gain.value = -0.5;
                splitter.connect(sideFromL, 0);
                splitter.connect(sideFromR, 1);
                sideFromL.connect(sideDiff);
                sideFromR.connect(sideDiff);
                var sideScaleGain = ctx.createGain();
                sideDiff.connect(sideScaleGain);

                // Binaural Haas 3D Spatial Reflections (ensures 3D depth on mono & speaker playback)
                var haasHp = ctx.createBiquadFilter();
                haasHp.type = 'highpass';
                haasHp.frequency.value = 260;
                var haasLp = ctx.createBiquadFilter();
                haasLp.type = 'lowpass';
                haasLp.frequency.value = 7200;
                midSum.connect(haasHp);
                haasHp.connect(haasLp);

                var delayL = ctx.createDelay(0.05);
                delayL.delayTime.value = 0.0085;
                var delayR = ctx.createDelay(0.05);
                delayR.delayTime.value = 0.0135;
                haasLp.connect(delayL);
                haasLp.connect(delayR);

                var haasLL = ctx.createGain();
                var haasLR = ctx.createGain();
                var haasRR = ctx.createGain();
                var haasRL = ctx.createGain();
                delayL.connect(haasLL);
                delayL.connect(haasLR);
                delayR.connect(haasRR);
                delayR.connect(haasRL);

                var outLBus = ctx.createGain();
                var outRBus = ctx.createGain();
                var sideToRInvert = ctx.createGain();
                sideToRInvert.gain.value = -1;

                midOutGain.connect(outLBus);
                midOutGain.connect(outRBus);
                sideScaleGain.connect(outLBus);
                sideScaleGain.connect(sideToRInvert);
                sideToRInvert.connect(outRBus);

                haasLL.connect(outLBus);
                haasRL.connect(outLBus);
                haasRR.connect(outRBus);
                haasLR.connect(outRBus);

                var leftBankGain = ctx.createGain();
                var rightBankGain = ctx.createGain();
                outLBus.connect(leftBankGain);
                outRBus.connect(rightBankGain);

                var merger = ctx.createChannelMerger(2);
                leftBankGain.connect(merger, 0, 0);
                rightBankGain.connect(merger, 0, 1);

                // Room Reverb (ConvolverNode) + Dry/Wet Mix
                var reverbDryGain = ctx.createGain();
                var reverbHp = ctx.createBiquadFilter();
                reverbHp.type = 'highpass';
                reverbHp.frequency.value = 180;
                var convolver = ctx.createConvolver();
                var reverbWetGain = ctx.createGain();
                reverbWetGain.gain.value = 0;

                merger.connect(reverbDryGain);
                merger.connect(reverbHp);
                reverbHp.connect(convolver);
                convolver.connect(reverbWetGain);

                var postStageMix = ctx.createGain();
                reverbDryGain.connect(postStageMix);
                reverbWetGain.connect(postStageMix);

                // Loudness & Safety Brickwall Limiter
                var loudnessGainNode = ctx.createGain();
                var limiter = ctx.createDynamicsCompressor();
                limiter.threshold.value = -2.5;
                limiter.knee.value = 6;
                limiter.ratio.value = 12;
                limiter.attack.value = 0.002;
                limiter.release.value = 0.14;

                var dspWetGain = ctx.createGain();
                var masterOut = ctx.createGain();

                postStageMix.connect(loudnessGainNode);
                loudnessGainNode.connect(limiter);
                limiter.connect(dspWetGain);

                inputNode.connect(dryBypassGain);
                inputNode.connect(dspInputGain);
                dryBypassGain.connect(masterOut);
                dspWetGain.connect(masterOut);
                masterOut.connect(ctx.destination);

                state.graph = {
                    inputNode: inputNode,
                    dryBypassGain: dryBypassGain,
                    dspWetGain: dspWetGain,
                    eqFilters: eqFilters,
                    bassLowShelf: bassLowShelf,
                    bassKickPeak: bassKickPeak,
                    airShelf: airShelf,
                    centerVocalFilter: centerVocalFilter,
                    midOutGain: midOutGain,
                    sideScaleGain: sideScaleGain,
                    haasLL: haasLL,
                    haasLR: haasLR,
                    haasRR: haasRR,
                    haasRL: haasRL,
                    leftBankGain: leftBankGain,
                    rightBankGain: rightBankGain,
                    reverbDryGain: reverbDryGain,
                    convolver: convolver,
                    reverbWetGain: reverbWetGain,
                    loudnessGainNode: loudnessGainNode,
                    currentRoom: 'NONE'
                };
                return state.graph;
            }

            function resumeContextIfNeeded() {
                if (!state.ctx) return;
                if (state.ctx.state === 'suspended' && !state.resuming) {
                    state.resuming = true;
                    try {
                        var p = state.ctx.resume();
                        if (p && p.then) {
                            p.then(function() {
                                state.resuming = false;
                                hookAllMedia();
                            }, function() {
                                state.resuming = false;
                            });
                        } else {
                            state.resuming = false;
                        }
                    } catch (_) {
                        state.resuming = false;
                    }
                }
            }

            function tryHookElement(el) {
                if (!el || state.hooked.has(el)) return;
                if (!isCorsSafeMedia(el)) return;
                var g = ensureGraph();
                if (state.ctx.state !== 'running') {
                    resumeContextIfNeeded();
                    return;
                }
                try {
                    var srcNode = state.ctx.createMediaElementSource(el);
                    srcNode.connect(g.inputNode);
                    state.hooked.add(el);
                    state.hookCount++;
                    reportHookCount();
                    if (window.__aaDspCfg) {
                        applyConfigInternal(window.__aaDspCfg);
                    }
                } catch (_) {}
            }

            function hookAllMedia() {
                try {
                    var list = document.querySelectorAll('video, audio');
                    for (var i = 0; i < list.length; i++) {
                        var el = list[i];
                        if (!el.paused || el.readyState >= 1) {
                            tryHookElement(el);
                        }
                    }
                } catch (_) {}
            }

            function applyConfigInternal(cfg) {
                if (!cfg) return;
                var mediaList = document.querySelectorAll('video, audio');
                var hasMedia = mediaList.length > 0 || state.hookCount > 0;
                if (!hasMedia && !state.ctx) return;

                var g = ensureGraph();
                if (state.ctx.state === 'suspended') {
                    resumeContextIfNeeded();
                }
                hookAllMedia();

                var now = state.ctx.currentTime;
                var tc = 0.018;
                var enabled = !!cfg.enabled;

                g.dryBypassGain.gain.setTargetAtTime(enabled ? 0.0 : 1.0, now, tc);
                g.dspWetGain.gain.setTargetAtTime(enabled ? 1.0 : 0.0, now, tc);
                if (!enabled) return;

                var freqs = cfg.freqs || [];
                var gains = cfg.gains || [];
                var n = Math.min(20, Math.min(freqs.length, gains.length));
                var qVal = n <= 8 ? 1.25 : (n <= 16 ? 1.85 : 2.35);

                for (var i = 0; i < 20; i++) {
                    var flt = g.eqFilters[i];
                    if (i < n) {
                        var fType = i === 0 ? 'lowshelf' : (i === n - 1 ? 'highshelf' : 'peaking');
                        if (flt.type !== fType) flt.type = fType;
                        flt.frequency.setTargetAtTime(clamp(freqs[i], 20, 20000), now, tc);
                        flt.Q.setTargetAtTime(qVal, now, tc);
                        flt.gain.setTargetAtTime(clamp(gains[i], -15, 15), now, tc);
                    } else {
                        if (flt.type !== 'peaking') flt.type = 'peaking';
                        flt.gain.setTargetAtTime(0, now, tc);
                    }
                }

                var mask = (typeof cfg.speakerMask === 'number') ? (cfg.speakerMask & 255) : 255;
                var fc = (mask & 1) !== 0;
                var fr = (mask & 2) !== 0;
                var rs = (mask & 4) !== 0;
                var rr = (mask & 8) !== 0;
                var sub = (mask & 16) !== 0;
                var rl = (mask & 32) !== 0;
                var ls = (mask & 64) !== 0;
                var fl = (mask & 128) !== 0;

                var activeCount = (fc?1:0)+(fr?1:0)+(rs?1:0)+(rr?1:0)+(sub?1:0)+(rl?1:0)+(ls?1:0)+(fl?1:0);
                var bassUnit = clamp(cfg.bassBoost || 0, 0, 1);
                var v3d = clamp(cfg.virtualizer3D || 0, 0, 1);
                var loudUnit = clamp(cfg.loudnessGain || 0, 0, 1);

                // Sub-bass + kick
                var lowShelfGain = bassUnit * (sub ? 12.0 : 3.0) + (sub ? 1.2 : -2.6);
                var kickGain = bassUnit * (sub ? 4.5 : 1.0);
                g.bassLowShelf.gain.setTargetAtTime(lowShelfGain, now, tc);
                g.bassKickPeak.gain.setTargetAtTime(kickGain, now, tc);

                // 3D Surround spatial stage
                var sidePresence = (ls || rs) ? 1.0 : 0.45;
                var rearPresence = ((rl ? 1 : 0) + (rr ? 1 : 0)) / 2.0;

                g.airShelf.gain.setTargetAtTime(v3d * (1.4 + 1.8 * rearPresence), now, tc);
                g.centerVocalFilter.gain.setTargetAtTime(fc ? (1.6 + v3d * 0.9) : -4.5, now, tc);
                g.midOutGain.gain.setTargetAtTime(fc ? 1.0 : 0.62, now, tc);

                var sideWidth = 1.0 + v3d * (0.60 + 0.65 * sidePresence + 0.50 * rearPresence);
                g.sideScaleGain.gain.setTargetAtTime(sideWidth, now, tc);

                var haas = v3d * (0.16 + 0.16 * rearPresence + 0.08 * sidePresence);
                g.haasLL.gain.setTargetAtTime(haas, now, tc);
                g.haasRR.gain.setTargetAtTime(haas, now, tc);
                g.haasLR.gain.setTargetAtTime(-haas * 0.65, now, tc);
                g.haasRL.gain.setTargetAtTime(-haas * 0.65, now, tc);

                var leftBank = (fl ? 1.0 : 0) + (ls ? 0.9 : 0) + (rl ? 0.85 : 0);
                var rightBank = (fr ? 1.0 : 0) + (rs ? 0.9 : 0) + (rr ? 0.85 : 0);
                var stageMute = activeCount === 0 ? 0.05 : 1.0;
                var lGain = (leftBank > 0 ? Math.min(1.26, 0.56 + (leftBank / 2.75) * 0.60) : (fc ? 0.24 : 0.06)) * stageMute;
                var rGain = (rightBank > 0 ? Math.min(1.26, 0.56 + (rightBank / 2.75) * 0.60) : (fc ? 0.24 : 0.06)) * stageMute;
                g.leftBankGain.gain.setTargetAtTime(lGain, now, tc);
                g.rightBankGain.gain.setTargetAtTime(rGain, now, tc);

                // Room Reverb
                var room = cfg.reverbRoom || 'NONE';
                var roomWetMap = {
                    NONE: 0.0,
                    SMALL_ROOM: 0.16,
                    MEDIUM_ROOM: 0.22,
                    LARGE_ROOM: 0.27,
                    MEDIUM_HALL: 0.31,
                    LARGE_HALL: 0.36,
                    PLATE: 0.23
                };
                var baseWet = roomWetMap[room] || 0.0;
                if (room !== 'NONE' && activeCount > 0) {
                    if (g.currentRoom !== room) {
                        var ir = buildRoomImpulse(state.ctx, room);
                        if (ir) {
                            g.convolver.buffer = ir;
                            g.currentRoom = room;
                        }
                    }
                    var wet = baseWet * (0.55 + 0.45 * v3d);
                    g.reverbWetGain.gain.setTargetAtTime(wet, now, tc);
                    g.reverbDryGain.gain.setTargetAtTime(1.0 - wet * 0.22, now, tc);
                } else {
                    g.reverbWetGain.gain.setTargetAtTime(0.0, now, tc);
                    g.reverbDryGain.gain.setTargetAtTime(1.0, now, tc);
                }

                // Loudness boost
                var loudDb = loudUnit * 9.5 * (activeCount === 0 ? 0.0 : (fc ? 1.0 : 0.8));
                g.loudnessGainNode.gain.setTargetAtTime(dbToLinear(loudDb), now, tc);
            }

            window.__aaDspApply = function(cfg) {
                if (cfg) window.__aaDspCfg = cfg;
                applyConfigInternal(window.__aaDspCfg);
            };

            function onMediaGestureOrPlay(el) {
                if (state.ctx && state.ctx.state === 'suspended') {
                    resumeContextIfNeeded();
                } else if (!state.ctx && (el || document.querySelector('video, audio'))) {
                    ensureGraph();
                    resumeContextIfNeeded();
                }
                if (el) tryHookElement(el);
                hookAllMedia();
                if (window.__aaDspCfg) applyConfigInternal(window.__aaDspCfg);
            }

            ['play', 'playing', 'loadeddata', 'canplay'].forEach(function(ev) {
                document.addEventListener(ev, function(e) {
                    var t = e && e.target;
                    if (t && (t.tagName === 'VIDEO' || t.tagName === 'AUDIO')) {
                        onMediaGestureOrPlay(t);
                    }
                }, true);
            });

            ['pointerdown', 'touchstart', 'click', 'keydown'].forEach(function(ev) {
                document.addEventListener(ev, function() {
                    if (state.ctx || document.querySelector('video, audio')) {
                        onMediaGestureOrPlay(null);
                    }
                }, true);
            });

            if (window.HTMLMediaElement && HTMLMediaElement.prototype.play) {
                var origPlay = HTMLMediaElement.prototype.play;
                HTMLMediaElement.prototype.play = function() {
                    var self = this;
                    try { onMediaGestureOrPlay(self); } catch (_) {}
                    return origPlay.apply(self, arguments);
                };
            }

            if (window.MutationObserver && document.documentElement) {
                var mo = new MutationObserver(function() {
                    if (document.querySelector('video, audio')) {
                        hookAllMedia();
                    }
                });
                mo.observe(document.documentElement, { childList: true, subtree: true });
            }

            window.addEventListener('yt-navigate-finish', function() {
                setTimeout(function() { onMediaGestureOrPlay(null); }, 250);
            }, true);

            hookAllMedia();
        })();
    """.trimIndent()
}
