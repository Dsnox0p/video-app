// Older WebViews lack roundRect.
if(window.CanvasRenderingContext2D&&!CanvasRenderingContext2D.prototype.roundRect)CanvasRenderingContext2D.prototype.roundRect=function(a,b,w,h,r){r=Math.min(r||0,w/2,h/2);this.moveTo(a+r,b);this.arcTo(a+w,b,a+w,b+h,r);this.arcTo(a+w,b+h,a,b+h,r);this.arcTo(a,b+h,a,b,r);this.arcTo(a,b,a+w,b,r);this.closePath()};
// Small helpers shared by the games. They run only inside the app (offline, no network).
const Nova = {
  id: document.documentElement.dataset.game || 'game',
  best() { try { return window.NovaGame ? NovaGame.best(Nova.id) : (+localStorage.getItem('best_' + Nova.id) || 0); } catch (e) { return 0; } },
  score(n) { document.getElementById('sc').textContent = 'Score ' + n; document.getElementById('bs').textContent = Math.max(n, Nova.best()); },
  mid(t) { document.getElementById('mid').textContent = t; },
  over(score) {
    score = Math.max(0, Math.floor(score)); const was = Nova.best();
    try { if (window.NovaGame) NovaGame.over(Nova.id, score); else if (score > was) localStorage.setItem('best_' + Nova.id, score); } catch (e) {}
    Nova.show('Game over', 'Score ' + score + '  \u00b7  Best ' + Math.max(score, was), 'Play again');
  },
  show(t, p, b) {
    const m = document.getElementById('msg');
    m.innerHTML = '<h1></h1><p></p><button class="big"></button>';
    m.children[0].textContent = t; m.children[1].textContent = p; m.children[2].textContent = b;
    m.children[2].onclick = () => { m.style.display = 'none'; Nova.restart(); };
    m.style.display = 'flex';
  },
  size(c, w, h) {
    c.width = w; c.height = h;
    const fit = () => { const k = Math.min(innerWidth / w, (innerHeight - 20) / h); c.style.width = w * k + 'px'; c.style.height = h * k + 'px'; };
    fit(); addEventListener('resize', fit);
  },
  pos(c, e) { const r = c.getBoundingClientRect(); return { x: (e.clientX - r.left) * c.width / r.width, y: (e.clientY - r.top) * c.height / r.height }; },
  swipe(cb) {
    let sx, sy;
    addEventListener('pointerdown', e => { sx = e.clientX; sy = e.clientY; });
    addEventListener('pointerup', e => {
      if (sx == null) return; const dx = e.clientX - sx, dy = e.clientY - sy; sx = null;
      if (Math.max(Math.abs(dx), Math.abs(dy)) < 24) return;
      cb(Math.abs(dx) > Math.abs(dy) ? (dx < 0 ? 'l' : 'r') : (dy < 0 ? 'u' : 'd'));
    });
    addEventListener('keydown', e => { const k = { ArrowLeft: 'l', ArrowRight: 'r', ArrowUp: 'u', ArrowDown: 'd' }[e.key]; if (k) cb(k); });
  },
  countdown(seconds, end) {
    let left = seconds; Nova.mid(left + 's'); clearInterval(Nova._t);
    Nova._t = setInterval(() => { left--; Nova.mid(Math.max(left, 0) + 's'); if (left <= 0) { clearInterval(Nova._t); end(); } }, 1000);
  },
  rand(n) { return Math.floor(Math.random() * n); }
};
document.body.insertAdjacentHTML('afterbegin', '<div id="hud"><span id="sc">Score 0</span><span id="mid"></span><span>Best <b id="bs">0</b></span></div><div id="msg"></div>');
document.getElementById('bs').textContent = Nova.best();
