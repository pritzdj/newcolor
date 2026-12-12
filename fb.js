/* Garden of North East — sync layer.
   Connects the ledger to Firebase (sign-in, live sync, offline cache) and to the
   device it runs on (Android app, browser, installed desktop app). */
(function () {
  'use strict';
  var A = window.GNEAndroid || null;
  var pending = {}, seq = 0;
  window.__gneDone = function (id, ok) { var r = pending[id]; delete pending[id]; if (r) r(!!ok); };
  function call(fn) { return new Promise(function (res) { var id = 'c' + (++seq); pending[id] = res; fn(id); }); }

  /* ---------- device: saving files, printing, copying ---------- */
  var downloads = {
    save: function (o) {
      var d = o.data, name = o.filename || 'file';
      var p = d && d.text ? d.text() : Promise.resolve(String(d || ''));
      return p.then(function (t) {
        var mime = (d && d.type) || 'text/plain';
        if (A) return call(function (id) { A.saveFile(id, name, t, mime); }).then(function (ok) { if (!ok) throw new Error('not saved'); });
        var url = URL.createObjectURL(new Blob([t], { type: mime }));
        var a = document.createElement('a'); a.href = url; a.download = name; document.body.appendChild(a); a.click();
        setTimeout(function () { URL.revokeObjectURL(url); a.remove(); }, 2000);
      });
    }
  };
  var desktop = {
    window: {
      print: function () {
        if (A) return call(function (id) { A.print(id, document.title || 'Print'); });
        window.print(); return Promise.resolve(true);
      }
    }
  };
  if (A) {
    try {
      var cb = navigator.clipboard || {};
      Object.defineProperty(navigator, 'clipboard', { configurable: true, value: Object.assign(Object.create(cb), {
        writeText: function (t) { A.copy(String(t)); return Promise.resolve(); }
      }) });
    } catch (e) {}
  }

  /* ---------- Firebase config ---------- */
  function readConfig() {
    if (window.GNE_FIREBASE && window.GNE_FIREBASE.apiKey) return window.GNE_FIREBASE;
    try { var s = JSON.parse(localStorage.getItem('gne-fb-config') || 'null'); if (s && s.apiKey) return s; } catch (e) {}
    return null;
  }
  function parseConfig(text) {
    var out = {}, re = /["']?(apiKey|authDomain|projectId|storageBucket|messagingSenderId|appId|measurementId)["']?\s*:\s*["']([^"']+)["']/g, m;
    while ((m = re.exec(text))) out[m[1]] = m[2];
    return out.apiKey && out.projectId && out.appId ? out : null;
  }
  var cfg = readConfig();
  window.GNE_FB = true;

  /* ---------- the sign-in card (drawn inside the ledger's own welcome screen) ---------- */
  var esc = function (s) { return String(s).replace(/[&<>"']/g, function (c) { return { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]; }); };
  var F = 'display:grid;gap:12px;text-align:left';
  var I = 'font:16px Figtree,system-ui,sans-serif;width:100%;box-sizing:border-box;padding:12px;border:1px solid #bcc8bd;border-radius:10px;background:#fff;color:#1f3f1d';
  function body(html) {
    var go = function () { var b = document.getElementById('gBody'); if (b) b.innerHTML = html; else setTimeout(go, 30); return b; };
    go();
  }
  function msg(t) { var e = document.getElementById('fbMsg'); if (e) { e.textContent = t; e.hidden = !t; } }
  function niceError(e) {
    var c = (e && e.code) || '';
    if (/invalid-credential|wrong-password|user-not-found|invalid-email/.test(c)) return 'Wrong email or password.';
    if (/too-many-requests/.test(c)) return 'Too many tries. Wait a few minutes, or reset your password.';
    if (/network/.test(c)) return 'No internet connection. Connect and try again.';
    if (/user-disabled/.test(c)) return 'This account has been turned off by the owner.';
    if (/api-key|configuration|invalid-api/.test(c)) return 'The Firebase settings look wrong. Tap "Change Firebase settings" below.';
    return (e && e.message) || 'Something went wrong. Try again.';
  }

  function setupCard() {
    body('<form id="fbSetup" style="' + F + '"><p style="margin:0">Connect the ledger to your Firebase project. In Firebase: ⚙️ Project settings → Your apps → Web app, then copy the <b>firebaseConfig</b> block and paste it here.</p>' +
      '<textarea id="fbCfg" rows="7" style="' + I + ';font:13px ui-monospace,monospace" placeholder="apiKey: &quot;…&quot;, authDomain: &quot;…&quot;, projectId: &quot;…&quot; …"></textarea>' +
      '<p id="fbMsg" hidden style="margin:0;color:#b3261e;font-size:15px"></p><button class="p" type="submit">Connect</button></form>');
    setTimeout(function () {
      var f = document.getElementById('fbSetup'); if (!f) return setupCard();
      f.onsubmit = function (ev) {
        ev.preventDefault();
        var c = parseConfig(document.getElementById('fbCfg').value);
        if (!c) return msg('That does not look like a firebaseConfig block. It needs apiKey, projectId and appId.');
        try { localStorage.setItem('gne-fb-config', JSON.stringify(c)); } catch (e) {}
        location.reload();
      };
    }, 60);
  }

  function signInCard(note) {
    body('<form id="fbIn" style="' + F + '">' +
      (note ? '<p style="margin:0;color:#30622d;font-size:15px">' + esc(note) + '</p>' : '') +
      '<label style="display:grid;gap:4px;font-weight:600;font-size:14px">Email<input id="fbEmail" type="email" autocomplete="username" required style="' + I + '"></label>' +
      '<label style="display:grid;gap:4px;font-weight:600;font-size:14px">Password<input id="fbPass" type="password" autocomplete="current-password" required style="' + I + '"></label>' +
      '<p id="fbMsg" hidden style="margin:0;color:#b3261e;font-size:15px"></p>' +
      '<button class="p" type="submit" id="fbGo">Sign in</button>' +
      '<div style="display:flex;justify-content:space-between;gap:10px;flex-wrap:wrap;font-size:14px">' +
      '<a href="#" id="fbForgot" style="color:#30622d">Forgot password?</a>' +
      (window.GNE_FIREBASE && window.GNE_FIREBASE.apiKey ? '' : '<a href="#" id="fbReset" style="color:#7a6320">Change Firebase settings</a>') +
      '</div><p style="margin:0;font-size:13px;color:#55644f">Accounts are added by the owner in Firebase → Authentication → Users.</p></form>');
    setTimeout(function () {
      var f = document.getElementById('fbIn'); if (!f) return signInCard(note);
      try { var last = localStorage.getItem('gne-last-email'); if (last) document.getElementById('fbEmail').value = last; } catch (e) {}
      f.onsubmit = function (ev) {
        ev.preventDefault();
        var em = document.getElementById('fbEmail').value.trim(), pw = document.getElementById('fbPass').value;
        var b = document.getElementById('fbGo'); b.disabled = true; b.textContent = 'Signing in…'; msg('');
        try { localStorage.setItem('gne-last-email', em); } catch (e) {}
        firebase.auth().signInWithEmailAndPassword(em, pw).catch(function (e) { b.disabled = false; b.textContent = 'Sign in'; msg(niceError(e)); });
      };
      document.getElementById('fbForgot').onclick = function (ev) {
        ev.preventDefault();
        var em = document.getElementById('fbEmail').value.trim();
        if (!em) return msg('Type your email first, then tap "Forgot password?" again.');
        firebase.auth().sendPasswordResetEmail(em).then(function () { msg(''); signInCard('A password reset link has been sent to ' + em + '.'); }, function (e) { msg(niceError(e)); });
      };
      var r = document.getElementById('fbReset');
      if (r) r.onclick = function (ev) { ev.preventDefault(); try { localStorage.removeItem('gne-fb-config'); } catch (e) {} location.reload(); };
    }, 60);
  }

  /* ---------- Firebase start ---------- */
  var fs = null, authUser = null, readyResolve;
  var signedIn = new Promise(function (r) { readyResolve = r; });

  if (!cfg || !window.firebase) {
    setupCard();
  } else {
    try {
      firebase.initializeApp(cfg);
      fs = firebase.firestore();
      fs.settings({ ignoreUndefinedProperties: true, experimentalAutoDetectLongPolling: true, merge: true });
      fs.enablePersistence({ synchronizeTabs: true }).catch(function () {});
      firebase.auth().onAuthStateChanged(function (u) {
        if (u) {
          authUser = u;
          var name = u.displayName || '';
          fs.collection('users').doc(u.uid).get().then(function (s) {
            var d = s.exists ? s.data() : {};
            if (!name) name = d.name || (u.email || '').split('@')[0];
            fs.collection('users').doc(u.uid).set({ name: name, email: u.email || '', seen: new Date().toISOString() }, { merge: true }).catch(function () {});
            readyResolve(name);
          }, function () { readyResolve(name || (u.email || '').split('@')[0]); });
        } else if (!authUser) {
          signInCard();
        } else {
          location.reload();
        }
      });
    } catch (e) {
      setupCard();
      setTimeout(function () { msg('Could not start Firebase: ' + (e.message || e)); }, 100);
    }
  }

  var nameCache = {};
  var userApi = {
    id: function () { return Promise.resolve(authUser.uid); },
    profiles: function (ids) {
      return Promise.all(ids.map(function (id) {
        if (nameCache[id]) return Promise.resolve([id, nameCache[id]]);
        return fs.collection('users').doc(id).get().then(function (s) {
          var n = s.exists ? (s.data().name || s.data().email || 'Someone') : 'Someone';
          nameCache[id] = n; return [id, n];
        }, function () { return [id, 'Someone']; });
      })).then(function (rows) { var o = {}; rows.forEach(function (r) { o[r[0]] = { name: r[1] }; }); return o; });
    },
    isOwner: function () { return Promise.resolve(false); },
    canEdit: function () { return Promise.resolve(true); },
    can: function () { return Promise.resolve(true); }
  };

  window.claude = {
    use: function (n) {
      if (n === 'downloads') return Promise.resolve(downloads);
      if (n === 'desktop') return Promise.resolve(desktop);
      if (n === 'db') return signedIn.then(function () { return fs; });
      if (n === 'user') return signedIn.then(function (name) { nameCache[authUser.uid] = name; return userApi; });
      return Promise.resolve(null);
    }
  };

  /* ---------- account actions used by the Settings page ---------- */
  window.GNE_account = {
    email: function () { return authUser ? authUser.email : ''; },
    rename: function (n) {
      if (!authUser || !n) return Promise.resolve();
      nameCache[authUser.uid] = n;
      return Promise.all([
        authUser.updateProfile({ displayName: n }).catch(function () {}),
        fs.collection('users').doc(authUser.uid).set({ name: n }, { merge: true })
      ]);
    },
    signOut: function () { return firebase.auth().signOut().then(function () { authUser = null; location.reload(); }); }
  };

  /* Installable on computers (Chrome or Edge: Install app) and cached for offline start. */
  if (!A && 'serviceWorker' in navigator && location.protocol === 'https:') {
    window.addEventListener('load', function () { navigator.serviceWorker.register('sw.js').catch(function () {}); });
  }
})();
