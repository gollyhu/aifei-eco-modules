/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

/* aifei-tools-demo 前端逻辑：请求封装 + Vue 实例 + 滚动联动 + 十个入口的区块逻辑 */

var API = '/tools/demo';

/**
 * 唯一请求入口：GET 用 query，POST 用 JSON body。
 * 成功返回 data；失败抛出 { code, msg }，msg 为可读中文。
 */
function request(path, options) {
    options = options || {};
    var method = options.method || 'GET';
    var init = {
        method: method,
        credentials: 'same-origin',
        headers: {}
    };
    if (method === 'POST') {
        init.headers['Content-Type'] = 'application/json';
        init.body = JSON.stringify(options.body || {});
    }

    return fetch(API + path, init).then(function (res) {
        return res.text().then(function (text) {
            var json;
            try {
                json = JSON.parse(text);
            } catch (e) {
                throw { code: -1, msg: '响应不是合法 JSON（请确认 18200 端口是本 Demo）' };
            }
            if (json.code !== 0) {
                throw { code: json.code, msg: json.msg || '操作失败' };
            }
            return json.data || {};
        });
    }).catch(function (err) {
        if (err && typeof err.code !== 'undefined') {
            throw err;
        }
        throw { code: -1, msg: '服务未启动或连接失败（请确认 18200 端口已启动）' };
    });
}

function qs(params) {
    var parts = [];
    Object.keys(params).forEach(function (key) {
        var value = params[key];
        if (value !== null && typeof value !== 'undefined') {
            parts.push(encodeURIComponent(key) + '=' + encodeURIComponent(value));
        }
    });
    return parts.length === 0 ? '' : '?' + parts.join('&');
}

var app = Vue.createApp({
    data: function () {
        return {
            demoVersion: '1.0.0-SNAPSHOT',
            meta: {},
            metaOk: false,
            active: 'sec-mask',
            spyLockUntil: 0,
            scrollScheduled: false,

            zeroEntries: [
                { id: 'mask', label: '脱敏 mask', section: 'sec-mask' },
                { id: 'captcha-local', label: '验证码 captcha（单机）', section: 'sec-captcha-local' },
                { id: 'kdf', label: '密钥派生 kdf', section: 'sec-kdf' },
                { id: 'crypto', label: '摘要 crypto', section: 'sec-crypto' },
                { id: 'random', label: '安全随机 random', section: 'sec-random' },
                { id: 'xml', label: 'XML 解析 xml', section: 'sec-xml' },
                { id: 'codec', label: 'gzip 解压 codec', section: 'sec-codec' }
            ],
            kernelEntries: [
                { id: 'qr', label: '二维码 qr（ZXing）', section: 'sec-qr' },
                { id: 'ipdb', label: 'IP 归属地 ipdb', section: 'sec-ipdb' },
                { id: 'captcha-cluster', label: '验证码 captcha（集群）', section: 'sec-captcha-cluster' }
            ],

            maskRules: ['phone', 'idCard', 'bankCard', 'email', 'name',
                'fixedPhone', 'password', 'address', 'ip'],
            mask: {
                rule: 'phone',
                value: '13800138000',
                result: null,
                error: '',
                busy: false
            },

            captcha: {
                type: 'CHAR',
                token: '',
                imageBase64: '',
                expireAt: 0,
                ttlSeconds: 0,
                storeMode: 'local',
                input: '',
                error: '',
                busy: false,
                verifyBusy: false,
                passed: false,
                verifyError: ''
            },
            captchaMode: {
                storeMode: 'local',
                cluster: false,
                cacheVersion: '1.2.0-SNAPSHOT',
                cacheType: 'caffeine',
                irreversible: true,
                note: ''
            },
            modeOk: false,
            clusterBusy: false,
            clusterError: '',
            clusterNotice: '',

            kdf: {
                hkdf: { ikm: 'demo-ikm', salt: 'demo-salt', info: 'demo-info', keyLen: 32, result: null, error: '', busy: false },
                pbkdf2: { password: 'demo-password', salt: 'demo-salt', iterations: 10000, keyLen: 32, result: null, error: '', busy: false },
                hmac: { secret: 'demo-secret', keyLen: 64, result: null, error: '', busy: false }
            },

            crypto: {
                text: 'aifei-tools demo',
                key: 'demo-secret',
                result: null,
                error: '',
                busy: false,
                expected: '',
                actual: '',
                compareBusy: false,
                compareError: '',
                compare: { result: null }
            },

            random: {
                length: 16,
                result: null,
                tokenResult: null,
                error: '',
                busy: false,
                tokenBusy: false
            },

            xml: {
                text: '<order id="12345"><item>book</item><qty>2</qty></order>',
                result: null,
                error: '',
                busy: false,
                escapeText: 'a&b<c>"d"\'',
                escapeResult: null,
                escapeError: '',
                escapeBusy: false
            },

            codec: {
                text: 'aifei-tools gzip demo 中文',
                gzipResult: null,
                error: '',
                busy: false,
                gunzipResult: null,
                gunzipError: '',
                gunzipBusy: false
            },

            qr: {
                text: 'https://example.com/order/12345',
                size: 300,
                margin: 4,
                ecc: 'M',
                result: null,
                imageBase64: '',
                error: '',
                busy: false,
                decodeResult: null,
                decodeError: '',
                decodeBusy: false
            },

            ipdb: {
                ip: '81.2.69.142',
                result: null,
                error: '',
                busy: false
            },
            ipdbState: {},
            ipdbReady: false,
            ipdbGeoIp: false,
            ipdbSwitchBusy: false,
            ipdbSwitchError: ''
        };
    },

    computed: {
        storeModeText: function () {
            return this.captchaMode.cluster ? '集群（本进程全局）' : '单机';
        }
    },

    methods: {
        pretty: function (value) {
            try {
                return JSON.stringify(value, null, 2);
            } catch (e) {
                return String(value);
            }
        },

        /* ===== 菜单与滚动联动 ========================================== */

        go: function (section) {
            this.active = section;
            this.spyLockUntil = Date.now() + 900;
            var el = document.getElementById(section);
            if (el) {
                el.scrollIntoView({ behavior: 'smooth', block: 'start' });
            }
        },

        onScroll: function () {
            if (this.scrollScheduled) {
                return;
            }
            this.scrollScheduled = true;
            var self = this;
            window.requestAnimationFrame(function () {
                self.scrollScheduled = false;
                self.syncActiveByScroll();
            });
        },

        syncActiveByScroll: function () {
            if (Date.now() < this.spyLockUntil) {
                return;
            }
            var sections = document.querySelectorAll('[data-section]');
            if (!sections.length) {
                return;
            }
            var current = sections[0];
            var bestTop = -Infinity;
            for (var i = 0; i < sections.length; i++) {
                var top = sections[i].getBoundingClientRect().top;
                if (top <= 140 && top > bestTop) {
                    bestTop = top;
                    current = sections[i];
                }
            }
            if (this.active !== current.id) {
                this.active = current.id;
            }
        },

        /* ===== 首屏元信息 ============================================= */

        loadMeta: function () {
            var self = this;
            return request('/meta').then(function (data) {
                self.meta = data;
                self.metaOk = true;
                if (data.demoVersion) {
                    self.demoVersion = data.demoVersion;
                }
            }).catch(function (err) {
                self.metaOk = false;
                self.meta = { error: err.msg };
            });
        },

        /* ===== mask =================================================== */

        loadMaskRules: function () {
            var self = this;
            return request('/mask/rules').then(function (data) {
                if (data.rules && data.rules.length) {
                    self.maskRules = data.rules;
                }
            }).catch(function (err) {
                self.mask.error = err.msg;
            });
        },

        runMask: function () {
            var self = this;
            this.mask.busy = true;
            this.mask.error = '';
            return request('/mask/apply' + qs({ rule: this.mask.rule, value: this.mask.value }))
                .then(function (data) {
                    self.mask.result = data;
                }).catch(function (err) {
                    self.mask.error = err.msg;
                }).then(function () {
                    self.mask.busy = false;
                });
        },

        maskDemo: function (rule, value) {
            this.mask.rule = rule;
            this.mask.value = value;
            return this.runMask();
        },

        /* ===== captcha ================================================ */

        loadCaptchaMode: function () {
            var self = this;
            return request('/captcha/mode').then(function (data) {
                self.captchaMode = data;
                self.modeOk = true;
            }).catch(function (err) {
                self.modeOk = false;
                self.clusterError = err.msg;
            });
        },

        generateCaptcha: function () {
            var self = this;
            this.captcha.busy = true;
            this.captcha.error = '';
            this.captcha.passed = false;
            this.captcha.verifyError = '';
            return request('/captcha/generate' + qs({ type: this.captcha.type }))
                .then(function (data) {
                    self.captcha.token = data.token;
                    self.captcha.imageBase64 = data.imageBase64;
                    self.captcha.expireAt = data.expireAt;
                    self.captcha.ttlSeconds = data.ttlSeconds;
                    self.captcha.storeMode = data.storeMode;
                    self.captcha.input = '';
                }).catch(function (err) {
                    self.captcha.error = err.msg;
                }).then(function () {
                    self.captcha.busy = false;
                });
        },

        verifyCaptcha: function () {
            var self = this;
            this.captcha.verifyBusy = true;
            this.captcha.passed = false;
            this.captcha.verifyError = '';
            return request('/captcha/verify', {
                method: 'POST',
                body: { token: this.captcha.token, input: this.captcha.input }
            }).then(function (data) {
                self.captcha.passed = data.passed === true;
                self.captcha.storeMode = data.storeMode || self.captcha.storeMode;
            }).catch(function (err) {
                self.captcha.verifyError = err.msg;
            }).then(function () {
                self.captcha.verifyBusy = false;
            });
        },

        enableCluster: function () {
            var self = this;
            this.clusterBusy = true;
            this.clusterError = '';
            this.clusterNotice = '';
            return request('/captcha/cluster/enable', { method: 'POST', body: {} })
                .then(function (data) {
                    self.captchaMode = {
                        storeMode: data.storeMode || 'cluster',
                        cluster: data.cluster === true,
                        cacheVersion: data.cacheVersion || '1.2.0-SNAPSHOT',
                        cacheType: 'caffeine',
                        irreversible: true,
                        note: data.note || ''
                    };
                    self.modeOk = true;
                    // 切换前 token 存在旧存储：清空两区块的 token 与图片，提示重新生成
                    self.captcha.token = '';
                    self.captcha.imageBase64 = '';
                    self.captcha.input = '';
                    self.captcha.passed = false;
                    self.captcha.verifyError = '';
                    self.clusterNotice = '已切换到集群存储，请重新生成验证码（旧 token 已失效）';
                    return self.loadCaptchaMode();
                }).catch(function (err) {
                    self.clusterError = err.msg;
                    return self.loadCaptchaMode();
                }).then(function () {
                    self.clusterBusy = false;
                });
        },

        /* ===== kdf ==================================================== */

        runHkdf: function () {
            var self = this;
            var st = this.kdf.hkdf;
            st.busy = true;
            st.error = '';
            return request('/kdf/hkdf' + qs({
                ikm: st.ikm, salt: st.salt, info: st.info, keyLen: st.keyLen, hash: 'SHA256'
            })).then(function (data) {
                st.result = data;
            }).catch(function (err) {
                st.error = err.msg;
            }).then(function () {
                st.busy = false;
            });
        },

        runPbkdf2: function () {
            var self = this;
            var st = this.kdf.pbkdf2;
            st.busy = true;
            st.error = '';
            return request('/kdf/pbkdf2' + qs({
                password: st.password, salt: st.salt, iterations: st.iterations,
                keyLen: st.keyLen, hash: 'SHA256'
            })).then(function (data) {
                st.result = data;
            }).catch(function (err) {
                st.error = err.msg;
            }).then(function () {
                st.busy = false;
            });
        },

        runHmac: function () {
            var self = this;
            var st = this.kdf.hmac;
            st.busy = true;
            st.error = '';
            return request('/kdf/hmac' + qs({
                secret: st.secret, keyLen: st.keyLen, hash: 'SHA512'
            })).then(function (data) {
                st.result = data;
            }).catch(function (err) {
                st.error = err.msg;
            }).then(function () {
                st.busy = false;
            });
        },

        /* ===== crypto ================================================= */

        runDigest: function () {
            var self = this;
            this.crypto.busy = true;
            this.crypto.error = '';
            return request('/crypto/digest' + qs({ text: this.crypto.text, key: this.crypto.key }))
                .then(function (data) {
                    self.crypto.result = data;
                }).catch(function (err) {
                    self.crypto.error = err.msg;
                }).then(function () {
                    self.crypto.busy = false;
                });
        },

        compareDemo: function (equal) {
            var base = (this.crypto.result && this.crypto.result.hmacSha256) || 'demo-hmac-value';
            this.crypto.expected = base;
            this.crypto.actual = equal ? base : base + 'x';
            return this.runCompare();
        },

        runCompare: function () {
            var self = this;
            this.crypto.compareBusy = true;
            this.crypto.compareError = '';
            return request('/crypto/compare' + qs({
                expected: this.crypto.expected, actual: this.crypto.actual
            })).then(function (data) {
                self.crypto.compare.result = data;
            }).catch(function (err) {
                self.crypto.compareError = err.msg;
            }).then(function () {
                self.crypto.compareBusy = false;
            });
        },

        /* ===== random ================================================= */

        runRandom: function () {
            var self = this;
            this.random.busy = true;
            this.random.error = '';
            return request('/random/string' + qs({ length: this.random.length }))
                .then(function (data) {
                    self.random.result = data;
                }).catch(function (err) {
                    self.random.error = err.msg;
                }).then(function () {
                    self.random.busy = false;
                });
        },

        runToken: function () {
            var self = this;
            this.random.tokenBusy = true;
            this.random.error = '';
            return request('/random/token').then(function (data) {
                self.random.tokenResult = data;
            }).catch(function (err) {
                self.random.error = err.msg;
            }).then(function () {
                self.random.tokenBusy = false;
            });
        },

        /* ===== xml ==================================================== */

        runXmlParse: function () {
            var self = this;
            this.xml.busy = true;
            this.xml.error = '';
            return request('/xml/parse', {
                method: 'POST',
                body: { xml: this.xml.text }
            }).then(function (data) {
                self.xml.result = data;
            }).catch(function (err) {
                self.xml.error = err.msg;
            }).then(function () {
                self.xml.busy = false;
            });
        },

        xmlXxeDemo: function () {
            this.xml.text = '<!DOCTYPE foo [<!ENTITY xxe SYSTEM "file:///etc/passwd">]><foo>&xxe;</foo>';
            return this.runXmlParse();
        },

        runXmlEscape: function () {
            var self = this;
            this.xml.escapeBusy = true;
            this.xml.escapeError = '';
            return request('/xml/escape' + qs({ text: this.xml.escapeText }))
                .then(function (data) {
                    self.xml.escapeResult = data;
                }).catch(function (err) {
                    self.xml.escapeError = err.msg;
                }).then(function () {
                    self.xml.escapeBusy = false;
                });
        },

        /* ===== codec ================================================== */

        runGzip: function () {
            var self = this;
            this.codec.busy = true;
            this.codec.error = '';
            return request('/codec/gzip' + qs({ text: this.codec.text }))
                .then(function (data) {
                    self.codec.gzipResult = data;
                }).catch(function (err) {
                    self.codec.error = err.msg;
                }).then(function () {
                    self.codec.busy = false;
                });
        },

        runGunzip: function () {
            var self = this;
            if (!this.codec.gzipResult) {
                this.codec.gunzipError = '请先生成 gzip 字节';
                return Promise.resolve();
            }
            this.codec.gunzipBusy = true;
            this.codec.gunzipError = '';
            return request('/codec/gunzip', {
                method: 'POST',
                body: { gzipBase64: this.codec.gzipResult.gzipBase64 }
            }).then(function (data) {
                self.codec.gunzipResult = data;
            }).catch(function (err) {
                self.codec.gunzipError = err.msg;
            }).then(function () {
                self.codec.gunzipBusy = false;
            });
        },

        runGunzipInvalid: function () {
            var self = this;
            this.codec.gunzipBusy = true;
            this.codec.gunzipError = '';
            return request('/codec/gunzip', {
                method: 'POST',
                body: { gzipBase64: 'bm90LWEtZ3ppcC1ieXRlcw==' }
            }).then(function (data) {
                self.codec.gunzipResult = data;
            }).catch(function (err) {
                self.codec.gunzipError = err.msg;
            }).then(function () {
                self.codec.gunzipBusy = false;
            });
        },

        /* ===== qr ===================================================== */

        runQrEncode: function () {
            var self = this;
            this.qr.busy = true;
            this.qr.error = '';
            return request('/qr/encode', {
                method: 'POST',
                body: { text: this.qr.text, size: this.qr.size, margin: this.qr.margin, ecc: this.qr.ecc }
            }).then(function (data) {
                self.qr.result = data;
                self.qr.imageBase64 = data.pngBase64;
            }).catch(function (err) {
                self.qr.error = err.msg;
            }).then(function () {
                self.qr.busy = false;
            });
        },

        qrChineseDemo: function () {
            this.qr.text = '订单 12345 已发货';
            return this.runQrEncode();
        },

        runQrDecode: function () {
            var self = this;
            this.qr.decodeBusy = true;
            this.qr.decodeError = '';
            return request('/qr/decode', {
                method: 'POST',
                body: { pngBase64: this.qr.imageBase64 }
            }).then(function (data) {
                self.qr.decodeResult = data;
            }).catch(function (err) {
                self.qr.decodeError = err.msg;
            }).then(function () {
                self.qr.decodeBusy = false;
            });
        },

        runQrDecodeInvalid: function () {
            var self = this;
            this.qr.decodeBusy = true;
            this.qr.decodeError = '';
            return request('/qr/decode', {
                method: 'POST',
                body: { pngBase64: 'bm90LWEtcG5nLWltYWdl' }
            }).then(function (data) {
                self.qr.decodeResult = data;
            }).catch(function (err) {
                self.qr.decodeError = err.msg;
            }).then(function () {
                self.qr.decodeBusy = false;
            });
        },

        /* ===== ipdb =================================================== */

        loadIpdbState: function () {
            var self = this;
            return request('/ipdb/state').then(function (data) {
                self.ipdbState = data;
                self.ipdbReady = data.ready === true;
                self.ipdbGeoIp = data.geoIpEnabled === true;
            }).catch(function (err) {
                self.ipdbState = { ready: false, error: err.msg };
                self.ipdbReady = false;
            });
        },

        toggleGeoIp: function (event) {
            var self = this;
            var wanted = event.target.checked;
            this.ipdbSwitchBusy = true;
            this.ipdbSwitchError = '';
            return request('/ipdb/geoip', {
                method: 'POST',
                body: { enabled: wanted }
            }).then(function (data) {
                self.ipdbGeoIp = data.geoIpEnabled === true;
                return self.loadIpdbState();
            }).catch(function (err) {
                self.ipdbSwitchError = err.msg;
                event.target.checked = self.ipdbGeoIp;
            }).then(function () {
                self.ipdbSwitchBusy = false;
            });
        },

        ipSample: function (ip) {
            this.ipdb.ip = ip;
            return this.runIpSearch();
        },

        runIpSearch: function () {
            var self = this;
            this.ipdb.busy = true;
            this.ipdb.error = '';
            return request('/ipdb/search' + qs({ ip: this.ipdb.ip }))
                .then(function (data) {
                    self.ipdb.result = data;
                }).catch(function (err) {
                    self.ipdb.error = err.msg;
                }).then(function () {
                    self.ipdb.busy = false;
                });
        }
    },

    mounted: function () {
        var self = this;

        // 首屏并发：任一失败只影响对应徽标，不阻塞页面
        this.loadMeta();
        this.loadCaptchaMode();
        this.loadIpdbState();

        window.addEventListener('scroll', function () {
            self.onScroll();
        }, { passive: true });

        // hash 深链：#mask -> sec-mask，#sec-mask 亦可
        var hash = (window.location.hash || '').replace('#', '');
        if (hash) {
            var section = hash.indexOf('sec-') === 0 ? hash : 'sec-' + hash;
            if (document.getElementById(section)) {
                this.go(section);
            }
        }
    }
});

app.mount('#tools-demo-app');
