(() => {
  const motion = matchMedia('(prefers-reduced-motion: reduce)');
  const demo = document.querySelector('.moth-demo');
  const playButton = demo.querySelector('button');
  if (location.protocol === 'file:') {
    const link = demo.querySelector('a');
    link.removeAttribute('download');
    link.target = '_blank';
    link.rel = 'noopener';
    link.textContent = document.documentElement.lang === 'zh-CN' ? '打开 sheet.png ↗' : 'Open sheet.png ↗';
  }
  const playLabel = playButton.textContent;
  function setPlaying(playing) {
    demo.classList.toggle('playing', playing);
    playButton.textContent = playing ? (document.documentElement.lang === 'zh-CN' ? '停止' : 'Stop') : playLabel;
  }
  playButton.hidden = false;
  playButton.addEventListener('click', () => setPlaying(!demo.classList.contains('playing')));
  demo.addEventListener('animationend', () => setPlaying(false));
  window.addEventListener('hashchange', () => setPlaying(false));
  motion.addEventListener('change', () => setPlaying(false));
  const sheets = {
    body: {file: 'luna-moth', w: 24, h: 20, columns: 1},
    trail: {file: 'comet-pennant', w: 56, h: 14, columns: 1},
    pickup: {file: 'paper-peony', w: 32, h: 32, columns: 4}
  };

  function paint(pen, key, sheet, time) {
    const poster = time === null;
    const t = poster ? 1 : Math.min(time / 1600, 1);
    const frame = poster ? 0 : Math.floor(time / 100) % 8;
    pen.clearRect(0, 0, 232, 80);
    pen.imageSmoothingEnabled = false;

    function stamp(index, x, y, scale) {
      const {image, w, h, columns} = sheet;
      pen.drawImage(image, index % columns * w, Math.floor(index / columns) * h, w, h,
        Math.round(x - w * scale / 2), Math.round(y - h * scale / 2), w * scale, h * scale);
    }
    function spark(x, y, color, size) {
      pen.fillStyle = color;
      pen.fillRect(x - size, y, 1 + 2 * size, 1);
      pen.fillRect(x, y - size, 1, 1 + 2 * size);
    }
    const color = {body:'#acffe1',trail:'#ddbdff',pickup:'#ffcf99'}[key];
    for (let i = 0; i < 29; i++) {
      const x = (i * 61 + 47) % 211 + 11;
      const y = (i * i * 43 + 32) % 68 + 6;
      pen.globalAlpha = .5 + .33 * Math.cos(i + 7 * t);
      spark(x, y, color, i % 8 === 0 ? 1 : 0);
    }
    pen.globalAlpha = 1;
    if (key === 'body') {
      stamp(frame, 116 + 13 * Math.sin(2 * Math.PI * t), 39 - 7 * Math.sin(4 * Math.PI * t), 2.7);
      spark(82, 29, color, 1);
      spark(149, 46, color, 2);
    } else if (key === 'trail') {
      // Keep the two ends of the ribbon intact, tiling the middle of the sheet.
      const length = Math.round(28 + 124 * t);
      for (let x = 0; x < length; x++) {
        const column = x < 10 ? x : x >= length - 14 ? 56 - length + x : 10 + (x - 10) % 32;
        const h = Math.round(8 + 16 * Math.min(1, x / 110));
        const y = 54 - x * .18 + 9 * Math.sin(x / 23 + t * Math.PI * 2);
        pen.drawImage(sheet.image, column, frame * sheet.h, 1, sheet.h,
          31 + x, Math.round(y - h / 2), 1, h);
      }
    } else {
      stamp(poster ? 3 : Math.min(7, Math.floor(time / 110)), 116, 40, 2.4);
      for (let i = 0; i < 14; i++) {
        const a = i * 2.4;
        const radius = (19 + i * 2) * (poster ? 1 : Math.min(1, t * 2.4));
        spark(Math.round(116 + radius * Math.cos(a)), Math.round(40 + radius * Math.sin(a) * .68),
          i % 2 ? color : '#ff909a', i % 3 ? 0 : 1);
      }
    }
  }

  for (const plate of document.querySelectorAll('[data-specimen]')) {
    const key = plate.dataset.specimen;
    const sheet = {...sheets[key]};
    const replay = plate.querySelector('.replay');
    const pen = plate.querySelector('canvas').getContext('2d');
    if (!pen) continue;
    let animation;
    function reset() {
      cancelAnimationFrame(animation);
      paint(pen, key, sheet, null);
    }
    function play() {
      cancelAnimationFrame(animation);
      const start = performance.now();
      const end = key === 'pickup' ? 920 : 1600;
      let last = -100;
      function tick(now) {
        const elapsed = Math.max(0, now - start);
        if (elapsed >= end) return reset();
        if (elapsed - last >= 40) {
          paint(pen, key, sheet, elapsed);
          last = elapsed;
        }
        animation = requestAnimationFrame(tick);
      }
      animation = requestAnimationFrame(tick);
    }

    sheet.image = new Image();
    sheet.image.onload = () => {
      reset();
      replay.hidden = false;
      replay.addEventListener('click', play);
      plate.addEventListener('pointerenter', e => {
        if (e.pointerType === 'mouse' && !motion.matches) play();
      });
      document.addEventListener('visibilitychange', () => { if (document.hidden) reset(); });
      motion.addEventListener('change', reset);
    };
    sheet.image.src = 'art/' + sheet.file + '.png';
  }
})();
