(function () {
  var api = window.FundAdvisorApi;

  function $(id) {
    return document.getElementById(id);
  }

  function setStatus(text) {
    $('auth-status').textContent = text || '';
  }

  async function doAuth(mode) {
    var form = $('form-auth');
    var username = (form.elements.namedItem('username').value || '').trim();
    var password = (form.elements.namedItem('password').value || '').trim();

    if (!username || !password) {
      setStatus('请输入用户名和密码');
      return;
    }

    setStatus(mode === 'register' ? '注册中...' : '登录中...');

    try {
      var path = mode === 'register' ? '/api/auth/register' : '/api/auth/login';
      var data = await api.apiFetch(path, {
        method: 'POST',
        body: JSON.stringify({ username: username, password: password }),
      });

      // 后端 Jackson SNAKE_CASE：TokenResponse.accessToken -> access_token
      var accessToken = (data && (data.access_token || data.accessToken)) ? (data.access_token || data.accessToken) : '';
      if (!accessToken) {
        setStatus('未拿到 access_token');
        return;
      }

      api.setToken(accessToken);
      window.location.href = '/';

    } catch (e) {
      setStatus(e && e.message ? e.message : '操作失败');
    }
  }

  function bind() {
    $('btn-login').addEventListener('click', function () {
      doAuth('login');
    });

    $('btn-register').addEventListener('click', function () {
      doAuth('register');
    });

    $('btn-clear').addEventListener('click', function () {
      api.clearToken();
      setStatus('已清除 token');
    });

    // 如果已经有 token，直接跳首页
    if (api.getToken()) {
      window.location.href = '/';
      return;
    }
  }

  bind();
})();
