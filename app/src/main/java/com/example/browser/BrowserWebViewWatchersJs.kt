package com.example.browser

internal val LOGIN_WATCHER_JS = """
    (function() {
        function hasVisiblePassword() {
            var pwds = document.querySelectorAll('input[type="password"]');
            for (var i = 0; i < pwds.length; i++) {
                var r = pwds[i].getBoundingClientRect();
                if (r.width > 0 && r.height > 0) return true;
            }
            return false;
        }
        function reportPresence() {
            if (window.AABrowseBridge && window.AABrowseBridge.onLoginFormPresence) {
                window.AABrowseBridge.onLoginFormPresence(hasVisiblePassword());
            }
        }
        reportPresence();

        if (window.__aaLoginHooked) return;
        window.__aaLoginHooked = true;

        var lastUser = '';
        var lastSentKey = '';
        var lastSentAt = 0;

        function findUsernameNear(passEl) {
            var scope = (passEl && passEl.form) ? passEl.form : (passEl && passEl.closest('div, section, main')) || document;
            var candidates = scope.querySelectorAll('input[type="email"], input[autocomplete*="username" i], input[name*="user" i], input[name*="email" i], input[name*="login" i], input[type="tel"], input[type="text"]');
            for (var i = 0; i < candidates.length; i++) {
                var v = (candidates[i].value || '').trim();
                if (v) return v;
            }
            return lastUser;
        }

        document.addEventListener('input', function(e) {
            var t = e.target;
            if (!t || t.tagName !== 'INPUT') return;
            var type = (t.type || 'text').toLowerCase();
            if (type === 'email' || type === 'text' || type === 'tel') {
                var val = (t.value || '').trim();
                if (val) lastUser = val;
            }
        }, true);

        function captureFromScope(root) {
            var searchRoot = (root && root.querySelectorAll) ? root : document;
            var pwds = searchRoot.querySelectorAll('input[type="password"]');
            if (!pwds.length && searchRoot !== document) {
                pwds = document.querySelectorAll('input[type="password"]');
            }
            for (var i = 0; i < pwds.length; i++) {
                var pEl = pwds[i];
                var pass = pEl.value || '';
                if (!pass) continue;
                var user = findUsernameNear(pEl);
                var key = location.hostname + '|' + user + '|' + pass;
                var now = Date.now();
                if (key === lastSentKey && (now - lastSentAt) < 3000) return;
                lastSentKey = key;
                lastSentAt = now;
                if (window.AABrowseBridge && window.AABrowseBridge.onLoginSubmitted) {
                    window.AABrowseBridge.onLoginSubmitted(location.href, user, pass);
                }
                return;
            }
        }

        document.addEventListener('submit', function(e) {
            captureFromScope(e.target);
        }, true);

        document.addEventListener('click', function(e) {
            var btn = e.target && e.target.closest ? e.target.closest('button, input[type="submit"], [role="button"]') : null;
            if (btn) {
                captureFromScope(btn.form || document);
            }
        }, true);

        document.addEventListener('keydown', function(e) {
            if (e.key === 'Enter' && e.target && e.target.tagName === 'INPUT') {
                captureFromScope(e.target.form || document);
            }
        }, true);

        document.addEventListener('focusin', function(e) {
            if (e.target && e.target.tagName === 'INPUT') {
                setTimeout(reportPresence, 80);
            }
        }, true);

        if (window.MutationObserver && document.body) {
            var obsTimer = null;
            var mo = new MutationObserver(function() {
                if (obsTimer) return;
                obsTimer = setTimeout(function() {
                    obsTimer = null;
                    reportPresence();
                }, 450);
            });
            mo.observe(document.body, { childList: true, subtree: true });
        }
    })();
""".trimIndent()

internal val MEDIA_PLAYBACK_WATCHER_JS = """
    (function() {
        function isAnyMediaPlaying() {
            var els = document.querySelectorAll('video, audio');
            for (var i = 0; i < els.length; i++) {
                var el = els[i];
                if (!el.paused && !el.ended) return true;
            }
            return false;
        }
        var pauseDebounce = null;
        window.__aaReportMediaState = function(immediate) {
            var playing = isAnyMediaPlaying();
            if (playing) {
                if (pauseDebounce) {
                    clearTimeout(pauseDebounce);
                    pauseDebounce = null;
                }
                if (window.__aaLastReportedPlaying !== true) {
                    window.__aaLastReportedPlaying = true;
                    if (window.AABrowseBridge && window.AABrowseBridge.onMediaPlaying) {
                        window.AABrowseBridge.onMediaPlaying(true);
                    }
                }
                return;
            }
            var notifyStopped = function() {
                pauseDebounce = null;
                var stillPlaying = isAnyMediaPlaying();
                if (window.__aaLastReportedPlaying !== stillPlaying) {
                    window.__aaLastReportedPlaying = stillPlaying;
                    if (window.AABrowseBridge && window.AABrowseBridge.onMediaPlaying) {
                        window.AABrowseBridge.onMediaPlaying(stillPlaying);
                    }
                }
            };
            if (immediate) {
                if (pauseDebounce) clearTimeout(pauseDebounce);
                notifyStopped();
            } else if (!pauseDebounce) {
                pauseDebounce = setTimeout(notifyStopped, 250);
            }
        };
        if (window.__aaMediaWatcherHooked) {
            window.__aaReportMediaState(true);
            return;
        }
        window.__aaMediaWatcherHooked = true;
        window.__aaLastReportedPlaying = null;
        ['play', 'playing'].forEach(function(ev) {
            document.addEventListener(ev, function(e) {
                var t = e && e.target;
                if (t && (t.tagName === 'VIDEO' || t.tagName === 'AUDIO')) {
                    window.__aaReportMediaState(true);
                }
            }, true);
        });
        ['pause', 'ended', 'emptied', 'abort'].forEach(function(ev) {
            document.addEventListener(ev, function(e) {
                var t = e && e.target;
                if (t && (t.tagName === 'VIDEO' || t.tagName === 'AUDIO')) {
                    window.__aaReportMediaState(false);
                }
            }, true);
        });
        window.addEventListener('yt-navigate-finish', function() {
            setTimeout(function() { window.__aaReportMediaState(false); }, 300);
        }, true);
        window.__aaReportMediaState(true);
    })();
""".trimIndent()

internal val YOUTUBE_COMPAT_JS = """
    (function() {
        if (window.__aaYtCompatHooked) return;
        window.__aaYtCompatHooked = true;
        window.__aaYtLastTap = Date.now();
        var lastHref = location.href;
        var recoverWindowStart = 0;
        var recoverCount = 0;

        ['pointerdown', 'touchstart', 'keydown', 'click'].forEach(function(ev) {
            document.addEventListener(ev, function() {
                window.__aaYtLastTap = Date.now();
            }, true);
        });

        document.addEventListener('play', function(e) {
            var v = e && e.target;
            if (v && v.tagName === 'VIDEO') {
                v.__aaUserPaused = false;
                v.__aaSeenPlayback = true;
            }
        }, true);

        document.addEventListener('playing', function(e) {
            var v = e && e.target;
            if (v && v.tagName === 'VIDEO') {
                v.__aaUserPaused = false;
                v.__aaSeenPlayback = true;
            }
        }, true);

        document.addEventListener('pause', function(e) {
            var v = e && e.target;
            if (!v || v.tagName !== 'VIDEO') return;
            var sinceTap = Date.now() - (window.__aaYtLastTap || 0);
            if (!window.__aaInBg && sinceTap <= 1400) {
                v.__aaUserPaused = true;
            }
        }, true);

        function checkYoutubeHealth() {
            try {
                if (location.href !== lastHref) {
                    lastHref = location.href;
                    recoverCount = 0;
                    recoverWindowStart = 0;
                    return;
                }
                var dialogs = document.querySelectorAll('yt-confirm-dialog-renderer');
                for (var i = 0; i < dialogs.length; i++) {
                    var dlg = dialogs[i];
                    if (dlg.offsetParent !== null) {
                        var confirmBtn = dlg.querySelector('#confirm-button button, #confirm-button');
                        if (confirmBtn) {
                            confirmBtn.click();
                        }
                    }
                }
                var skipBtn = document.querySelector('.ytp-ad-skip-button, .ytp-ad-skip-button-modern, .ytp-skip-ad-button');
                if (skipBtn && skipBtn.offsetParent !== null) {
                    skipBtn.click();
                }
                var videos = document.querySelectorAll('video');
                for (var j = 0; j < videos.length; j++) {
                    var v = videos[j];
                    if (!v.isConnected) continue;
                    var sinceTap = Date.now() - (window.__aaYtLastTap || 0);
                    var allowBgRecover = window.__aaBgPlay && window.__aaInBg;
                    if (v.__aaSeenPlayback && !v.__aaUserPaused && v.paused && !v.ended && v.currentTime > 1.0 && v.readyState >= 2 && (allowBgRecover || sinceTap > 1600)) {
                        var now = Date.now();
                        if (now - recoverWindowStart > 15000) {
                            recoverWindowStart = now;
                            recoverCount = 0;
                        }
                        if (allowBgRecover || recoverCount < 2) {
                            recoverCount++;
                            var p = v.play();
                            if (p && p.catch) p.catch(function() {});
                        }
                    }
                }
            } catch (_) {}
        }

        setInterval(checkYoutubeHealth, 1500);
    })();
""".trimIndent()

internal val HIDDEN_LINK_GUARD_JS = """
    (function() {
        try {
            function isCfChallengeNow() {
                return location.hostname === 'challenges.cloudflare.com' ||
                    location.pathname.indexOf('/cdn-cgi/') === 0 ||
                    location.search.indexOf('__cf_chl_') !== -1 ||
                    !!window._cf_chl_opt ||
                    !!document.getElementById('challenge-form') ||
                    !!document.getElementById('cf-turnstile') ||
                    !!document.getElementById('challenge-stage') ||
                    !!document.getElementById('challenge-running') ||
                    !!document.querySelector('script[src*="challenges.cloudflare.com"], iframe[src*="challenges.cloudflare.com"]') ||
                    (document.title && (document.title.indexOf('Just a moment') !== -1 || document.title.indexOf('Attention Required') !== -1));
            }
            if (isCfChallengeNow()) {
                return;
            }
            if (window.__aaHiddenGuardHooked) return;
            window.__aaHiddenGuardHooked = true;

            var TAP_WINDOW_MS = 2600;
            window.__aaLastTap = { mainUrl: '', isTrap: false, anchorEl: null, at: 0 };

            function resolveHttpUrl(raw) {
                if (!raw || typeof raw !== 'string') return '';
                var trimmed = raw.trim();
                if (!trimmed || trimmed === '#' || /^javascript:/i.test(trimmed)) return '';
                try {
                    var u = new URL(trimmed, location.href);
                    if (u.protocol === 'http:' || u.protocol === 'https:') return u.href;
                } catch (_) {}
                return '';
            }

            function normalizeUrl(urlStr) {
                try {
                    var u = new URL(urlStr, location.href);
                    var host = u.hostname.toLowerCase().replace(/^www\./, '');
                    var path = u.pathname.replace(/\/+$/, '') || '/';
                    return u.protocol + '//' + host + path + u.search;
                } catch (_) {
                    return (urlStr || '').split('#')[0].replace(/\/+$/, '').toLowerCase();
                }
            }

            function urlsMatch(a, b) {
                if (!a || !b) return false;
                var na = normalizeUrl(a);
                var nb = normalizeUrl(b);
                if (na === nb) return true;
                var ba = na.split('?')[0];
                var bb = nb.split('?')[0];
                return ba === bb && (na.indexOf(nb) === 0 || nb.indexOf(na) === 0);
            }

            function isSameSiteUrl(urlStr) {
                try {
                    var u = new URL(urlStr, location.href);
                    var h1 = u.hostname.toLowerCase().replace(/^www\./, '');
                    var h2 = location.hostname.toLowerCase().replace(/^www\./, '');
                    if (h1 === h2) return true;
                    var p1 = h1.split('.');
                    var p2 = h2.split('.');
                    if (p1.length >= 2 && p2.length >= 2) {
                        return p1.slice(-2).join('.') === p2.slice(-2).join('.');
                    }
                } catch (_) {}
                return false;
            }

            function isOverlayTrapNode(node) {
                if (!node || node.nodeType !== 1) return false;
                if (node === document.body || node === document.documentElement) return false;
                try {
                    var st = window.getComputedStyle(node);
                    var op = parseFloat(st.opacity || '1');
                    if (op < 0.08 || st.visibility === 'hidden' || st.display === 'none') {
                        return true;
                    }
                    var rect = node.getBoundingClientRect();
                    var posOverlay = (st.position === 'fixed' || st.position === 'absolute');
                    if (posOverlay && rect.width >= (window.innerWidth * 0.82) && rect.height >= (window.innerHeight * 0.65)) {
                        var hasText = ((node.innerText || '').trim().length > 0);
                        var hasContent = !!node.querySelector('img,video,svg,input,button,canvas,textarea,select');
                        if (!hasText && !hasContent) return true;
                    }
                } catch (_) {}
                return false;
            }

            function hasTrapAncestor(el) {
                var cur = el;
                for (var i = 0; i < 4 && cur && cur !== document.body && cur !== documentElement; i++) {
                    if (isOverlayTrapNode(cur)) return true;
                    cur = cur.parentElement;
                }
                return false;
            }

            function getRecentTap() {
                var t = window.__aaLastTap;
                if (!t || (Date.now() - t.at) > TAP_WINDOW_MS) return null;
                return t;
            }

            function notifyHidden(hiddenUrl, mainUrl) {
                if (!hiddenUrl) return;
                if (window.AABrowseBridge && window.AABrowseBridge.onHiddenLinkDetected) {
                    window.AABrowseBridge.onHiddenLinkDetected(hiddenUrl, mainUrl || '');
                }
            }

            function captureTap(e) {
                if (isCfChallengeNow()) return;
                var raw = e && e.target;
                var el = (raw && raw.nodeType === 1) ? raw : (raw && raw.parentElement ? raw.parentElement : null);
                if (!el) return;

                var anchor = el.closest ? el.closest('a[href]') : null;
                var trap = hasTrapAncestor(el) || (anchor ? hasTrapAncestor(anchor) : false);
                var mainUrl = '';
                var anchorEl = null;

                if (!trap && anchor) {
                    var rawHref = (anchor.getAttribute('href') || '').trim();
                    var resolved = resolveHttpUrl(anchor.href || rawHref);
                    if (resolved && rawHref !== '#' && !/^javascript:/i.test(rawHref)) {
                        mainUrl = resolved;
                        anchorEl = anchor;
                    }
                } else if (!trap) {
                    var submitBtn = el.closest ? el.closest('button[type="submit"], input[type="submit"], button:not([type])') : null;
                    if (submitBtn && submitBtn.form && submitBtn.form.action) {
                        var actionUrl = resolveHttpUrl(submitBtn.form.action);
                        if (actionUrl) mainUrl = actionUrl;
                    }
                }

                window.__aaLastTap = {
                    mainUrl: mainUrl,
                    isTrap: trap,
                    anchorEl: anchorEl,
                    at: Date.now()
                };
                if (window.AABrowseBridge && window.AABrowseBridge.onTapTargetCaptured) {
                    window.AABrowseBridge.onTapTargetCaptured(mainUrl, trap);
                }
            }

            ['pointerdown', 'touchstart', 'mousedown'].forEach(function(ev) {
                window.addEventListener(ev, captureTap, true);
            });

            window.addEventListener('click', function(e) {
                if (isCfChallengeNow()) return;
                var raw = e && e.target;
                var el = (raw && raw.nodeType === 1) ? raw : (raw && raw.parentElement ? raw.parentElement : null);
                if (!el) return;
                var anchor = el.closest ? el.closest('a[href]') : null;
                var tap = getRecentTap();

                if (anchor) {
                    var curHref = resolveHttpUrl(anchor.href || anchor.getAttribute('href'));
                    if ((hasTrapAncestor(el) || hasTrapAncestor(anchor)) && curHref) {
                        e.preventDefault();
                        e.stopImmediatePropagation();
                        notifyHidden(curHref, '');
                        return;
                    }
                    if (tap && tap.anchorEl === anchor && tap.mainUrl && curHref && !urlsMatch(curHref, tap.mainUrl)) {
                        e.preventDefault();
                        e.stopImmediatePropagation();
                        notifyHidden(curHref, tap.mainUrl);
                        return;
                    }
                }
            }, true);

            var origOpen = window.open;
            window.open = function(url, target, features) {
                if (isCfChallengeNow()) return origOpen.apply(window, arguments);
                var tap = getRecentTap();
                var mainUrl = (tap && !tap.isTrap) ? tap.mainUrl : '';
                var rawStr = (url === undefined || url === null) ? '' : String(url).trim();

                if (!rawStr || rawStr === 'about:blank') {
                    var reported = false;
                    var reportPopunder = function(val) {
                        if (reported || !val) return;
                        var res = resolveHttpUrl(String(val));
                        if (res && (!tap || tap.isTrap || !mainUrl || !urlsMatch(res, mainUrl))) {
                            reported = true;
                            notifyHidden(res, mainUrl);
                        }
                    };
                    var fakeLoc = {
                        get href() { return 'about:blank'; },
                        set href(v) { reportPopunder(v); },
                        assign: function(v) { reportPopunder(v); },
                        replace: function(v) { reportPopunder(v); }
                    };
                    return {
                        closed: false,
                        opener: window,
                        focus: function() {},
                        blur: function() {},
                        close: function() {},
                        get location() { return fakeLoc; },
                        set location(v) { reportPopunder(v); },
                        document: { open: function() {}, write: function() {}, close: function() {}, location: fakeLoc }
                    };
                }

                var resolved = resolveHttpUrl(rawStr);
                if (resolved) {
                    if (tap && !tap.isTrap && mainUrl && urlsMatch(resolved, mainUrl)) {
                        return origOpen.apply(window, arguments);
                    }
                    notifyHidden(resolved, mainUrl);
                    return null;
                }
                return origOpen.apply(window, arguments);
            };

            var origAnchorClick = HTMLAnchorElement.prototype.click;
            HTMLAnchorElement.prototype.click = function() {
                if (isCfChallengeNow()) return origAnchorClick.apply(this, arguments);
                var resolved = resolveHttpUrl(this.href || this.getAttribute('href'));
                if (resolved) {
                    var tap = getRecentTap();
                    var mainUrl = (tap && !tap.isTrap) ? tap.mainUrl : '';
                    var isExplicitDownload = this.hasAttribute('download') && isSameSiteUrl(resolved);
                    var matchesUserTap = tap && !tap.isTrap &&
                        (this === tap.anchorEl || (mainUrl && urlsMatch(resolved, mainUrl)));
                    if (!isExplicitDownload && (!matchesUserTap || isOverlayTrapNode(this))) {
                        notifyHidden(resolved, mainUrl);
                        return;
                    }
                }
                return origAnchorClick.apply(this, arguments);
            };
        } catch (_) {}
    })();
""".trimIndent()
