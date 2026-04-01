(function () {
  function getToken() {
    try {
      return localStorage.getItem('token') || '';
    } catch (e) {
      return '';
    }
  }

  function setToken(token) {
    try {
      localStorage.setItem('token', token);
    } catch (e) {
      // ignore
    }
  }

  function clearToken() {
    try {
      localStorage.removeItem('token');
    } catch (e) {
      // ignore
    }
  }

  async function apiFetch(path, options) {
    var token = getToken();
    var opts = options || {};
    opts.headers = opts.headers || {};
    opts.headers['Content-Type'] = opts.headers['Content-Type'] || 'application/json';
    if (token) {
      opts.headers['Authorization'] = 'Bearer ' + token;
    }

    var res = await fetch(path, opts);

    if (res.status === 401) {
      clearToken();
      if (window.location.pathname !== '/login') {
        window.location.href = '/login';
      }
      var err401 = new Error('Unauthorized');
      err401.status = 401;
      throw err401;
    }

    var text = await res.text();
    var data = null;
    if (text) {
      try {
        data = JSON.parse(text);
      } catch (e) {
        data = text;
      }
    }

    if (!res.ok) {
      var message = (data && data.detail) ? data.detail : (typeof data === 'string' && data ? data : ('HTTP ' + res.status));
      var err = new Error(message);
      err.status = res.status;
      err.data = data;
      throw err;
    }

    return data;
  }

  window.FundAdvisorApi = {
    getToken: getToken,
    setToken: setToken,
    clearToken: clearToken,
    apiFetch: apiFetch,
  };
})();
