package com.example.browser

internal val DESKTOP_MODE_JS = """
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
            window.__aaDesktopMode = true;
            function applyDesktopViewport() {
                if (!window.__aaDesktopMode) return;
                var head = document.head || document.documentElement;
                if (!head) return;
                var metas = document.querySelectorAll('meta[name="viewport" i]');
                if (metas.length === 0) {
                    var m = document.createElement('meta');
                    m.name = 'viewport';
                    m.content = 'width=1280';
                    head.appendChild(m);
                } else {
                    for (var i = 0; i < metas.length; i++) {
                        var cur = metas[i].getAttribute('content') || '';
                        if (cur.indexOf('width=1280') === -1) {
                            metas[i].setAttribute('content', 'width=1280');
                        }
                    }
                }
            }
            applyDesktopViewport();
            if (!window.__aaDesktopViewportHooked) {
                window.__aaDesktopViewportHooked = true;
                document.addEventListener('DOMContentLoaded', applyDesktopViewport, true);
                var target = document.head || document.documentElement;
                if (window.MutationObserver && target) {
                    var mo = new MutationObserver(function() {
                        if (window.__aaDesktopMode) applyDesktopViewport();
                    });
                    mo.observe(target, { childList: true, attributes: true, attributeFilter: ['content'] });
                }
            }
        } catch (_) {}
    })();
""".trimIndent()

internal val FORCE_CONTEXT_MENU_JS = """
    (function() {
        var s = document.getElementById('aa-force-ctx') || document.createElement('style');
        s.id = 'aa-force-ctx';
        s.textContent = '* { -webkit-user-select: text !important; user-select: text !important; -webkit-touch-callout: default !important; }';
        (document.head || document.documentElement).appendChild(s);
        window.oncontextmenu = null;
        document.oncontextmenu = null;
        document.addEventListener('contextmenu', function(e) { e.stopPropagation(); }, true);
    })();
""".trimIndent()

internal val SCAN_DOM_MEDIA_JS = """
    (function() {
        var out = [];
        document.querySelectorAll('video, audio, source').forEach(function(el) {
            var src = el.currentSrc || el.src;
            if (src && src.indexOf('http') === 0) out.push({ url: src, type: 'media' });
        });
        document.querySelectorAll('a[href]').forEach(function(a) {
            var href = a.href || '';
            if (/\.(mp4|m3u8|mp3|webm|pdf|zip|apk|png|jpg|jpeg)(\?|$)/i.test(href)) {
                out.push({ url: href, type: 'link' });
            }
        });
        return JSON.stringify(out.slice(0, 60));
    })();
""".trimIndent()

internal val READER_EXTRACTION_JS = """
    (function() {
        var root = document.querySelector('article') || document.querySelector('main') || document.body;
        var title = (document.querySelector('h1') && document.querySelector('h1').innerText) || document.title || '';
        var authorEl = document.querySelector('[rel="author"], .author, .byline');
        var byline = authorEl ? authorEl.innerText.trim() : '';
        var blocks = root ? root.querySelectorAll('p, h2, h3, li, blockquote') : [];
        var paras = [];
        for (var i = 0; i < blocks.length; i++) {
            var txt = (blocks[i].innerText || '').trim();
            if (txt.length > 25) paras.push(txt);
        }
        return JSON.stringify({ title: title, byline: byline, paragraphs: paras.slice(0, 120) });
    })();
""".trimIndent()

internal val FORCE_VIDEO_FULLSCREEN_JS = """
    (function() {
        var v = document.querySelector('video');
        if (v) {
            if (v.requestFullscreen) v.requestFullscreen();
            else if (v.webkitEnterFullscreen) v.webkitEnterFullscreen();
            else {
                v.style.position = 'fixed';
                v.style.top = '0';
                v.style.left = '0';
                v.style.width = '100vw';
                v.style.height = '100vh';
                v.style.zIndex = '999999';
                v.style.background = '#000';
            }
            v.play && v.play();
        }
    })();
""".trimIndent()

internal val ENABLE_ELEMENT_PICKER_JS = """
    (function() {
        if (window.__aaPickerActive) return;
        window.__aaPickerActive = true;
        function buildSelector(el) {
            if (el.id && /^[a-zA-Z0-9_-]+$/.test(el.id)) return '#' + el.id;
            var tag = el.tagName.toLowerCase();
            if (el.className && typeof el.className === 'string') {
                var cls = el.className.trim().split(/\s+/).filter(function(c) { return /^[a-zA-Z0-9_-]+$/.test(c); }).slice(0, 2);
                if (cls.length) return tag + '.' + cls.join('.');
            }
            return tag;
        }
        window.__aaPickerHandler = function(e) {
            if (!window.__aaPickerActive) return;
            e.preventDefault();
            e.stopPropagation();
            var el = e.target;
            if (!el || el === document.body || el === document.documentElement) return;
            var sel = buildSelector(el);
            el.style.display = 'none';
            window.__aaPickerActive = false;
            document.removeEventListener('click', window.__aaPickerHandler, true);
            if (window.AABrowseBridge) {
                window.AABrowseBridge.onElementSelected(location.hostname, sel);
            }
        };
        document.addEventListener('click', window.__aaPickerHandler, true);
    })();
""".trimIndent()

internal val DISABLE_ELEMENT_PICKER_JS = """
    (function() {
        window.__aaPickerActive = false;
        if (window.__aaPickerHandler) {
            document.removeEventListener('click', window.__aaPickerHandler, true);
        }
    })();
""".trimIndent()

internal fun buildMuteJs(muted: Boolean): String = """
    (function() {
        var m = $muted;
        window.__aaTabMuted = m;
        document.querySelectorAll('video, audio').forEach(function(el) {
            el.muted = m;
        });
        if (m && !window.__aaMuteHooked) {
            window.__aaMuteHooked = true;
            document.addEventListener('play', function(e) {
                if (window.__aaTabMuted && e.target && (e.target.tagName === 'VIDEO' || e.target.tagName === 'AUDIO')) {
                    e.target.muted = true;
                }
            }, true);
        }
    })();
""".trimIndent()

internal fun buildBackgroundPlayJs(enabled: Boolean, inBackground: Boolean = false): String = """
    (function() {
        window.__aaBgPlay = $enabled;
        window.__aaInBg = $inBackground;
        if (window.__aaBgPlay) {
            document.querySelectorAll('video, audio').forEach(function(el) {
                if (!el.paused && !el.ended) {
                    el.__aaWantPlay = true;
                }
            });
        }
        if (!window.__aaBgHooked) {
            window.__aaBgHooked = true;
            window.__aaLastUserTap = 0;
            ['pointerdown', 'touchstart', 'keydown', 'click'].forEach(function(ev) {
                document.addEventListener(ev, function() {
                    window.__aaLastUserTap = Date.now();
                }, true);
            });
            try {
                var isCfPage = function() {
                    return location.hostname === 'challenges.cloudflare.com' ||
                        location.pathname.indexOf('/cdn-cgi/') === 0 ||
                        location.search.indexOf('__cf_chl_') !== -1 ||
                        !!window._cf_chl_opt ||
                        !!document.getElementById('challenge-form') ||
                        !!document.getElementById('cf-turnstile') ||
                        !!document.getElementById('challenge-stage') ||
                        !!document.querySelector('script[src*="challenges.cloudflare.com"], iframe[src*="challenges.cloudflare.com"]') ||
                        (document.title && (document.title.indexOf('Just a moment') !== -1 || document.title.indexOf('Attention Required') !== -1));
                };
                if (isCfPage()) return;
                var origHidden = Object.getOwnPropertyDescriptor(Document.prototype, 'hidden');
                var origVis = Object.getOwnPropertyDescriptor(Document.prototype, 'visibilityState');
                var origHasFocus = Document.prototype.hasFocus;
                Object.defineProperty(document, 'hidden', {
                    configurable: true,
                    get: function() {
                        if (window.__aaBgPlay && !isCfPage()) return false;
                        return origHidden && origHidden.get ? origHidden.get.call(document) : false;
                    }
                });
                Object.defineProperty(document, 'webkitHidden', {
                    configurable: true,
                    get: function() {
                        if (window.__aaBgPlay && !isCfPage()) return false;
                        return origHidden && origHidden.get ? origHidden.get.call(document) : false;
                    }
                });
                Object.defineProperty(document, 'visibilityState', {
                    configurable: true,
                    get: function() {
                        if (window.__aaBgPlay && !isCfPage()) return 'visible';
                        return origVis && origVis.get ? origVis.get.call(document) : 'visible';
                    }
                });
                Object.defineProperty(document, 'webkitVisibilityState', {
                    configurable: true,
                    get: function() {
                        if (window.__aaBgPlay && !isCfPage()) return 'visible';
                        return origVis && origVis.get ? origVis.get.call(document) : 'visible';
                    }
                });
                document.hasFocus = function() {
                    if (window.__aaBgPlay && !isCfPage()) return true;
                    return origHasFocus ? origHasFocus.call(document) : true;
                };
            } catch (_) {}

            ['visibilitychange', 'webkitvisibilitychange', 'pagehide', 'freeze'].forEach(function(ev) {
                document.addEventListener(ev, function(e) {
                    if (window.__aaBgPlay && !window._cf_chl_opt && !document.getElementById('cf-turnstile')) {
                        e.stopImmediatePropagation();
                    }
                }, true);
                window.addEventListener(ev, function(e) {
                    if (window.__aaBgPlay && !window._cf_chl_opt && !document.getElementById('cf-turnstile')) {
                        e.stopImmediatePropagation();
                    }
                }, true);
            });

            ['blur', 'focusout'].forEach(function(ev) {
                window.addEventListener(ev, function(e) {
                    if (window.__aaBgPlay && (!e || e.target === window || e.target === document)) {
                        e.stopImmediatePropagation();
                    }
                }, true);
            });

            ['play', 'playing'].forEach(function(ev) {
                document.addEventListener(ev, function(e) {
                    var el = e && e.target;
                    if (el && (el.tagName === 'VIDEO' || el.tagName === 'AUDIO')) {
                        el.__aaWantPlay = true;
                    }
                }, true);
            });

            document.addEventListener('ended', function(e) {
                var el = e && e.target;
                if (el && (el.tagName === 'VIDEO' || el.tagName === 'AUDIO')) {
                    el.__aaWantPlay = false;
                }
            }, true);

            var origPause = HTMLMediaElement.prototype.pause;
            window.__aaOrigMediaPause = origPause;
            HTMLMediaElement.prototype.pause = function() {
                var sinceTap = Date.now() - (window.__aaLastUserTap || 0);
                if (window.__aaBgPlay && !this.ended) {
                    if (window.__aaInBg || (sinceTap > 1200 && this.currentTime > 0 && !this.paused)) {
                        return;
                    }
                }
                this.__aaWantPlay = false;
                return origPause.apply(this, arguments);
            };

            document.addEventListener('pause', function(e) {
                var el = e && e.target;
                if (!el || (el.tagName !== 'VIDEO' && el.tagName !== 'AUDIO')) return;
                if (window.__aaBgPlay && window.__aaInBg && el.__aaWantPlay && !el.ended) {
                    setTimeout(function() {
                        if (window.__aaBgPlay && window.__aaInBg && el.__aaWantPlay && el.paused && !el.ended) {
                            try {
                                var p = el.play();
                                if (p && p.catch) p.catch(function() {});
                            } catch (_) {}
                        }
                    }, 60);
                    return;
                }
                var sinceTap = Date.now() - (window.__aaLastUserTap || 0);
                if (!window.__aaInBg && sinceTap <= 1200) {
                    el.__aaWantPlay = false;
                }
            }, true);

            window.__aaResumeBgMedia = function() {
                if (!window.__aaBgPlay) return;
                document.querySelectorAll('video, audio').forEach(function(el) {
                    if (el.__aaWantPlay && el.paused && !el.ended) {
                        try {
                            var p = el.play();
                            if (p && p.catch) p.catch(function() {});
                        } catch (_) {}
                    }
                });
            };

            window.__aaControlBgMedia = function(cmd) {
                var list = Array.prototype.slice.call(document.querySelectorAll('video, audio'));
                if (!list.length) return;
                var primary = null;
                for (var i = 0; i < list.length; i++) {
                    if (!list[i].paused && !list[i].ended) {
                        primary = list[i];
                        break;
                    }
                }
                if (!primary) {
                    for (var j = 0; j < list.length; j++) {
                        if (list[j].__aaWasControlled || list[j].__aaWantPlay || list[j].currentTime > 0) {
                            primary = list[j];
                            break;
                        }
                    }
                }
                if (!primary) primary = list[0];

                if (cmd === 'pause') {
                    list.forEach(function(el) {
                        if (!el.paused || el.__aaWantPlay) el.__aaWasControlled = true;
                        el.__aaWantPlay = false;
                        try {
                            if (window.__aaOrigMediaPause) {
                                window.__aaOrigMediaPause.call(el);
                            } else {
                                el.pause();
                            }
                        } catch (_) {}
                    });
                    if (window.__aaReportMediaState) window.__aaReportMediaState(true);
                } else if (cmd === 'play') {
                    primary.__aaWasControlled = true;
                    primary.__aaWantPlay = true;
                    try {
                        var pp = primary.play();
                        if (pp && pp.catch) pp.catch(function() {});
                    } catch (_) {}
                    if (window.__aaReportMediaState) window.__aaReportMediaState(true);
                } else if (cmd === 'toggle') {
                    if (!primary.paused && !primary.ended) {
                        window.__aaControlBgMedia('pause');
                    } else {
                        window.__aaControlBgMedia('play');
                    }
                } else if (cmd === 'rewind') {
                    try {
                        primary.currentTime = Math.max(0, (primary.currentTime || 0) - 10);
                    } catch (_) {}
                } else if (cmd === 'forward') {
                    try {
                        var dur = (typeof primary.duration === 'number' && isFinite(primary.duration)) ? primary.duration : 1e9;
                        primary.currentTime = Math.min(dur, (primary.currentTime || 0) + 10);
                    } catch (_) {}
                } else if (cmd === 'duck_start') {
                    list.forEach(function(el) {
                        if (el.__aaOrigVol === undefined) el.__aaOrigVol = el.volume;
                        try { el.volume = Math.min(el.volume, 0.25); } catch (_) {}
                    });
                } else if (cmd === 'duck_end') {
                    list.forEach(function(el) {
                        if (el.__aaOrigVol !== undefined) {
                            try { el.volume = el.__aaOrigVol; } catch (_) {}
                        }
                    });
                }
            };
        }
    })();
""".trimIndent()
