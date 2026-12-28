(function () {
    'use strict';

    var BASE = '/oss/demo';
    var logs = [];

    function $(id) { return document.getElementById(id); }

    function ok(res) { return !!res && res.code === 0; }

    function esc(value) {
        return String(value == null ? '' : value)
            .replace(/&/g, '&amp;')
            .replace(/</g, '&lt;')
            .replace(/>/g, '&gt;')
            .replace(/"/g, '&quot;')
            .replace(/'/g, '&#39;');
    }

    function now() {
        var d = new Date();
        function pad(n) { return n < 10 ? '0' + n : String(n); }
        return pad(d.getHours()) + ':' + pad(d.getMinutes()) + ':' + pad(d.getSeconds());
    }

    function textValue(data) {
        if (data == null) return '';
        return typeof data === 'string' ? data : JSON.stringify(data, null, 2);
    }

    function showToast(res) {
        var el = $('toast');
        el.textContent = (ok(res) ? '成功' : '失败') + ' · ' + (res.msg || (ok(res) ? 'OK' : '未知错误'));
        el.className = 'toast ' + (ok(res) ? 'ok' : 'err');
    }

    function addLog(endpoint, params, res, cost, url) {
        logs.unshift({
            time: now(),
            endpoint: endpoint,
            params: params || {},
            code: res.code,
            msg: res.msg || '',
            cost: Math.round(cost),
            raw: JSON.stringify({ url: url, response: res }),
            url: url
        });
        if (logs.length > 50) logs.pop();
        renderLogs();
    }

    function renderLogs() {
        var box = $('logList');
        if (!logs.length) {
            box.innerHTML = '<div class="log-empty">暂无调用记录</div>';
            return;
        }
        box.innerHTML = logs.map(function (item) {
            return '<div class="log-item">' +
                '<div class="log-head">' +
                    '<span class="log-time">' + esc(item.time) + '</span>' +
                    '<span class="log-endpoint">/' + esc(item.endpoint) + '</span>' +
                    '<span class="log-msg">' + esc(JSON.stringify(item.params)) + '</span>' +
                    '<span class="log-cost">' + esc(item.cost) + ' ms</span>' +
                    '<span class="log-code' + (item.code === 0 ? '' : ' err') + '">code ' + esc(item.code) + '</span>' +
                '</div>' +
                (item.msg ? '<div class="log-msg">' + esc(item.msg) + '</div>' : '') +
                '<details><summary>原始响应</summary><pre>' + esc(item.raw) + '</pre></details>' +
            '</div>';
        }).join('');
    }

    function call(endpoint, params) {
        var query = new URLSearchParams();
        Object.keys(params || {}).forEach(function (key) {
            var value = params[key];
            if (value !== undefined && value !== null && value !== '') query.append(key, String(value));
        });
        var qs = query.toString();
        var url = BASE + '/' + endpoint + (qs ? '?' + qs : '');
        var start = performance.now();

        return fetch(url, { method: 'GET', headers: { 'Accept': 'application/json' } })
            .then(function (response) { return response.json(); })
            .then(function (res) {
                addLog(endpoint, params, res, performance.now() - start, url);
                showToast(res);
                return res;
            })
            .catch(function (err) {
                var res = { code: -1, msg: '请求失败：' + err.message, data: null };
                addLog(endpoint, params, res, performance.now() - start, url);
                showToast(res);
                return res;
            });
    }

    function loadState() {
        return call('state', {}).then(function (res) {
            if (!ok(res)) {
                $('stateBadge').textContent = '状态读取失败';
                $('stateBadge').className = 'badge badge-err';
                return;
            }
            var platforms = (res.data && res.data.platforms) || [];
            $('platformText').textContent = platforms.length ? platforms.join('、') : '无';
            $('stateBadge').textContent = '就绪 · ' + platforms.length + ' 个平台';
            $('stateBadge').className = 'badge badge-ok';
        });
    }

    function upload() {
        return call('upload', {
            path: $('uploadPath').value,
            text: $('uploadText').value
        });
    }

    function download() {
        return call('download', { path: $('viewPath').value }).then(function (res) {
            if (ok(res)) $('contentResult').value = textValue(res.data);
        });
    }

    function deleteObject() {
        var path = $('deletePath').value;
        if (!window.confirm('确认删除对象：' + path + '？')) return Promise.resolve(null);
        return call('delete', { path: path });
    }

    function generateUrl() {
        return call('url', { path: $('urlPath').value, ttl: $('urlTtl').value })
            .then(function (res) {
                var box = $('urlResult');
                if (!ok(res)) {
                    box.textContent = '生成失败：' + (res.msg || '未知错误');
                    return;
                }
                var link = String(res.data || '');
                box.innerHTML = '<a href="' + esc(link) + '" target="_blank" rel="noopener">' + esc(link) + '</a>';
            });
    }

    $('refreshStateBtn').addEventListener('click', loadState);
    $('uploadBtn').addEventListener('click', upload);
    $('downloadBtn').addEventListener('click', download);
    $('copyContentBtn').addEventListener('click', function () {
        var text = $('contentResult').value;
        if (!text) return;
        if (navigator.clipboard && navigator.clipboard.writeText) {
            navigator.clipboard.writeText(text).then(function () {
                showToast({ code: 0, msg: '内容已复制' });
            });
            return;
        }
        $('contentResult').select();
        document.execCommand('copy');
    });
    $('deleteBtn').addEventListener('click', deleteObject);
    $('urlBtn').addEventListener('click', generateUrl);
    $('clearLogsBtn').addEventListener('click', function () {
        logs = [];
        renderLogs();
    });

    loadState();
}());
