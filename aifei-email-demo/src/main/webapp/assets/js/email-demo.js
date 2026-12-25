(function () {
    'use strict';

    var EMPTY_TEXT = {
        sendResult: '尚未发送',
        channelInfo: '加载中…',
        configError: '—',
        depMissing: '—',
        captured: '尚无捕获',
        state: '加载中…'
    };

    function el(id) { return document.getElementById(id); }
    function val(id) { return el(id).value.trim(); }
    function show(id, text) { el(id).textContent = text; }
    function showEmpty(id, text) { el(id).className = 'out empty'; el(id).textContent = text; }

    function getJSON(path) {
        return fetch(path, { method: 'GET' }).then(function (r) { return r.json(); });
    }

    function postJSON(path, body) {
        return fetch(path, {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify(body)
        }).then(function (r) { return r.json(); });
    }

    function refreshChannels() {
        return getJSON('/email/demo/channels').then(function (res) {
            var data = res.data || {};
            var names = data.channels || [];
            var select = el('channel');
            var current = select.value;
            select.innerHTML = '';
            names.forEach(function (name) {
                var opt = document.createElement('option');
                opt.value = name;
                opt.textContent = name + (name === data.default ? '（默认）' : '');
                select.appendChild(opt);
            });
            if (current) { select.value = current; }
            el('channelInfo').className = 'out';
            show('channelInfo', JSON.stringify(data, null, 2));
        });
    }

    function refreshCaptured() {
        return getJSON('/email/demo/captured').then(function (res) {
            var data = res.data || {};
            if (!data.last) {
                showEmpty('captured', EMPTY_TEXT.captured);
                return;
            }
            el('captured').className = 'out';
            show('captured', JSON.stringify(data, null, 2));
        });
    }

    function refreshState() {
        return getJSON('/email/demo/state').then(function (res) {
            el('state').className = 'out';
            show('state', JSON.stringify(res.data || res, null, 2));
        });
    }

    function sendBody() {
        return {
            channel: val('channel'),
            to: val('to'),
            cc: val('cc'),
            bcc: val('bcc'),
            subject: val('subject'),
            body: val('body'),
            html: val('html'),
            attachmentName: val('attachmentName'),
            attachmentContent: val('attachmentContent')
        };
    }

    function resetAll() {
        Object.keys(EMPTY_TEXT).forEach(function (id) {
            if (id === 'state' || id === 'channelInfo') { return; }
            showEmpty(id, EMPTY_TEXT[id]);
        });
    }

    function bind() {
        el('sendBtn').onclick = function () {
            postJSON('/email/demo/send', sendBody()).then(function (res) {
                var data = res.data || {};
                el('sendResult').className = 'out';
                show('sendResult', res.code === 0
                    ? JSON.stringify({ channel: data.channel, mime: data.mime }, null, 2)
                    : (res.msg || JSON.stringify(res)));
                return Promise.all([refreshCaptured(), refreshState()]);
            });
        };
        el('refreshChannels').onclick = refreshChannels;
        el('refreshCaptured').onclick = refreshCaptured;
        el('configErrorBtn').onclick = function () {
            getJSON('/email/demo/config-error').then(function (res) {
                el('configError').className = 'out';
                show('configError', (res.data && res.data.error) || res.msg || JSON.stringify(res));
            });
        };
        el('depMissingBtn').onclick = function () {
            getJSON('/email/demo/dependency-missing').then(function (res) {
                el('depMissing').className = 'out';
                show('depMissing', (res.data && res.data.error) || res.msg || JSON.stringify(res));
            });
        };
        el('resetBtn').onclick = function () {
            resetAll();
            return postJSON('/email/demo/clear', {}).then(function () {
                return Promise.all([refreshChannels(), refreshCaptured(), refreshState()]);
            });
        };
    }

    bind();
    resetAll();
    Promise.all([refreshChannels(), refreshCaptured(), refreshState()]);
})();
