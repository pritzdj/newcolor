/* Android bridge for Garden of North East stock.
   The page runs in its on-device mode; this file connects it to the phone:
   saving files, printing, copying and backup restore. */
(function () {
  var A = window.GNEAndroid;
  if (!A) return;
  var pending = {}, seq = 0;
  window.__gneDone = function (id, ok) {
    var r = pending[id]; delete pending[id]; if (r) r(!!ok);
  };
  function call(fn) {
    return new Promise(function (res) { var id = 'c' + (++seq); pending[id] = res; fn(id); });
  }
  window.claude = {
    use: function (name) {
      if (name === 'downloads') return Promise.resolve({
        save: function (o) {
          var d = o.data;
          var p = d && d.text ? d.text() : Promise.resolve(String(d || ''));
          return p.then(function (t) {
            var mime = (d && d.type) || 'text/html';
            return call(function (id) { A.saveFile(id, o.filename || 'file.html', t, mime); });
          }).then(function (ok) { if (!ok) throw new Error('not saved'); });
        }
      });
      if (name === 'desktop') return Promise.resolve({
        window: { print: function () { return call(function (id) { A.print(id, document.title || 'Print'); }); } }
      });
      return Promise.resolve(null);
    }
  };
  try {
    var cb = navigator.clipboard || {};
    Object.defineProperty(navigator, 'clipboard', { configurable: true, value: Object.assign(Object.create(cb), {
      writeText: function (t) { A.copy(String(t)); return Promise.resolve(); }
    }) });
  } catch (e) {}

  /* Replace the cloud sign-in card in Settings with one for this phone. */
  function phoneCard() {
    var me = document.getElementById('teamMe');
    if (!me || document.getElementById('phoneCard')) return;
    var card = me.closest('.card');
    card.id = 'phoneCard';
    var name = '';
    try { name = localStorage.getItem('gne-me') || ''; } catch (e) {}
    card.innerHTML =
      '<h2>This phone</h2><div id="teamMe" hidden></div>' +
      '<p class="mute" style="font-size:15px;margin-top:0">Your data is saved on this phone only and works without internet. ' +
      'Make a backup file regularly and keep it in Google Drive or send it to yourself, so nothing is lost if the phone is lost or reset.</p>' +
      '<label>Your name (for the greeting)<input id="phName" autocomplete="name"></label>' +
      '<div class="acts" style="margin-top:12px"><button data-act="backup">Save backup file</button>' +
      '<button id="phRestore">Restore from backup</button></div>' +
      '<input type="file" id="phFile" accept="application/json,.json,text/plain" hidden>' +
      '<p class="mute" style="font-size:14px">Restoring replaces everything on this phone with the backup.</p>';
    var n = card.querySelector('#phName'); n.value = name;
    n.addEventListener('change', function () { if (window.GNE_hooks) GNE_hooks.setName(n.value.trim()); });
    var f = card.querySelector('#phFile');
    card.querySelector('#phRestore').onclick = function () { f.value = ''; f.click(); };
    f.onchange = function () {
      var file = f.files && f.files[0]; if (!file) return;
      var r = new FileReader();
      r.onload = function () {
        if (confirm('Replace all data on this phone with this backup?')) GNE_hooks.restore(String(r.result));
      };
      r.readAsText(file);
    };
  }
  document.addEventListener('DOMContentLoaded', phoneCard);
  setTimeout(phoneCard, 0);
})();
