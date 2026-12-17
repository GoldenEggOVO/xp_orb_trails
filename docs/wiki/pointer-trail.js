(() => {
  const button = document.querySelector('.pointer-toggle');
  const allowed = matchMedia('(any-pointer: fine) and (prefers-reduced-motion: no-preference)');
  const canvas = document.createElement('canvas');
  canvas.className = 'pointer-layer';
  canvas.width = canvas.height = 200;
  canvas.setAttribute('aria-hidden', 'true');
  const pen = canvas.getContext('2d');
  if (!pen) return;

  const key = 'xot.wiki.pointer';
  let enabled = true;
  try { enabled = localStorage.getItem(key) !== 'off'; } catch {}
  const trail = [];
  const lifetime = 230;
  let frame = 0;
  let sample = 0;

  function clear() {
    cancelAnimationFrame(frame);
    frame = 0;
    trail.length = 0;
    canvas.hidden = true;
  }

  function draw(now) {
    const tip = trail.at(-1);
    const x = tip.x - 200;
    const y = tip.y - 200;
    pen.clearRect(0, 0, 200, 200);
    canvas.style.transform = `translate(${x}px, ${y}px)`;
    pen.lineCap = 'round';
    const light = document.querySelector('.theme').getAttribute('aria-pressed') === 'false';
    let distance = 0;
    for (let i = trail.length - 1; i > 0; i--) {
      const a = trail[i];
      const b = trail[i - 1];
      distance += Math.hypot(a.x - b.x, a.y - b.y);
      const age = Math.max((now - b.time) / lifetime, distance / 174);
      if (age >= 1) {
        trail.splice(0, i);
        break;
      }
      const color = age < .26 ? (light ? '#218653' : '#c0ff65')
        : age < .62 ? (light ? '#13829c' : '#54fada') : (light ? '#7140c5' : '#c59aff');
      pen.globalAlpha = (1 - age) * .83;
      pen.strokeStyle = color;
      pen.lineWidth = 2.6 - 2 * age;
      pen.beginPath();
      pen.moveTo((a.x - x) / 2, (a.y - y) / 2);
      pen.lineTo((b.x - x) / 2, (b.y - y) / 2);
      pen.stroke();
      if (b.spark && age > .16) {
        pen.fillStyle = color;
        pen.fillRect(Math.round((b.x - x) / 2) + 3, Math.round((b.y - y) / 2) - 4, 1.5, 1.5);
      }
    }
    if (trail.length < 2) return clear();
    pen.globalAlpha = Math.min(1, (1 - (now - tip.time) / lifetime) * 1.3);
    pen.fillStyle = light ? '#148965' : '#b7ff60';
    pen.fillRect(98, 99, 4, 2);
    pen.fillRect(99, 98, 2, 4);
    pen.fillStyle = '#f6ffdc';
    pen.fillRect(99, 99, 1.5, 1.5);
    canvas.hidden = false;
    frame = requestAnimationFrame(draw);
  }

  function move(event) {
    if (event.pointerType !== 'mouse' || event.buttons) return clear();
    const x = event.clientX;
    const y = event.clientY;
    const time = performance.now();
    const last = trail.at(-1);
    if (last) {
      const gap = Math.hypot(x - last.x, y - last.y);
      if (gap < 2) return;
      if (gap > 165 || time - last.time > 90) clear();
    }
    trail.push({ x, y, time, spark: ++sample % 5 === 0 });
    if (!frame && trail.length > 1) frame = requestAnimationFrame(draw);
  }

  function update() {
    clear();
    button.hidden = !allowed.matches;
    button.setAttribute('aria-pressed', String(enabled));
    button.title = document.documentElement.lang === 'zh-CN'
      ? (enabled ? '关闭鼠标尾迹' : '开启鼠标尾迹')
      : (enabled ? 'Turn off pointer trail' : 'Turn on pointer trail');
    if (allowed.matches && enabled) {
      document.body.append(canvas);
      window.addEventListener('pointermove', move, { passive: true });
    } else {
      window.removeEventListener('pointermove', move);
      canvas.remove();
    }
  }

  button.addEventListener('click', () => {
    enabled = !enabled;
    try { localStorage.setItem(key, enabled ? 'on' : 'off'); } catch {}
    update();
  });
  allowed.addEventListener('change', update);
  window.addEventListener('blur', clear);
  document.addEventListener('visibilitychange', clear);
  document.documentElement.addEventListener('pointerleave', clear);
  update();
})();
