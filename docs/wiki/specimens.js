(() => {
  const plate = document.querySelector('.plate');
  const canvas = plate.querySelector('canvas');
  const pen = canvas.getContext('2d');
  if (!pen) return;

  const assets = {
    body: {file: 'luna-moth', w: 24, h: 20, columns: 1},
    trail: {file: 'comet-pennant', w: 56, h: 14, columns: 1},
    pickup: {file: 'paper-peony', w: 32, h: 32, columns: 4}
  };
  const tabs = [...plate.querySelectorAll('[data-specimen]')];
  const toolbar = plate.querySelector('.plate-toolbar');
  const replay = plate.querySelector('.plate-replay');
  const fallback = plate.querySelector('.stage-fallback');
  const reduced = matchMedia('(prefers-reduced-motion: reduce)');
  let selected = 'body';
  let animation = 0;
  let onScreen = false;
  let firstView = true;

  function stamp(asset, frame, x, y, scale) {
    if (!asset.image.naturalWidth) return;
    pen.drawImage(asset.image, frame % asset.columns * asset.w, Math.floor(frame / asset.columns) * asset.h,
      asset.w, asset.h, Math.round(x - asset.w * scale / 2), Math.round(y - asset.h * scale / 2),
      asset.w * scale, asset.h * scale);
  }

  function ribbon(frame, progress) {
    const length = Math.round(34 + progress * 228);
    const left = 42;
    function height(x) {
      return 57 - x * 0.053 + 14 * Math.sin(x / 46 + 0.35) - 4 * Math.sin(x / 22);
    }
    // The sheet reserves 10 pixels for the tail and 14 for the head. Tile the middle.
    for (let x = 0; x < length; x++) {
      const column = x < 10 ? x : x >= length - 14 ? 56 - length + x : 10 + (x - 10) % 32;
      const thickness = Math.round(6 + 12 * Math.min(1, x / 100));
      pen.drawImage(assets.trail.image, column, frame * 14, 1, 14,
        left + x, Math.round(height(x) - thickness / 2), 1, thickness);
    }
    stamp(assets.body, frame, left + length, height(length), 1.5);
  }

  function draw(elapsed, poster = false) {
    pen.clearRect(0, 0, canvas.width, canvas.height);
    pen.imageSmoothingEnabled = false;
    const progress = poster ? 1 : Math.min(elapsed / 1600, 1);
    const frame = poster ? 0 : Math.floor(elapsed / 100) % 8;
    if (selected === 'body') {
      const x = 193 - 100 * (1 - progress) ** 2;
      const y = 51 + 11 * Math.sin(progress * Math.PI * 2);
      stamp(assets.body, frame, x, y, 3.5);
    } else if (selected === 'trail') {
      ribbon(frame, progress);
    } else if (!poster && elapsed < 420) {
      stamp(assets.body, frame, 137 + 49 * elapsed / 420, 50, 1.5);
    } else {
      const petal = poster ? 3 : Math.min(7, Math.floor((elapsed - 420) * 12 / 1000));
      stamp(assets.pickup, petal, 186, 52, 3);
    }
    fallback.hidden = true;
  }

  function stop() {
    cancelAnimationFrame(animation);
    animation = 0;
    if (assets[selected].image.naturalWidth) draw(0, true);
  }

  function play() {
    stop();
    if (!onScreen || document.hidden || !assets[selected].image.naturalWidth) return;
    const start = performance.now();
    const duration = selected === 'pickup' ? 1300 : 1600;
    let last = -100;
    function tick(now) {
      const elapsed = now - start;
      if (elapsed >= duration) {
        stop();
        return;
      }
      if (elapsed - last >= 32) {
        draw(elapsed);
        last = elapsed;
      }
      animation = requestAnimationFrame(tick);
    }
    animation = requestAnimationFrame(tick);
  }

  function select(tab) {
    firstView = false;
    selected = tab.dataset.specimen;
    for (const item of tabs) item.setAttribute('aria-pressed', String(item === tab));
    plate.querySelector('.plate-name').textContent = tab.dataset.title;
    plate.querySelector('.plate-description').textContent = tab.dataset.description;
    plate.querySelector('.plate-link').href = '#' + tab.dataset.chapter;
    plate.querySelector('.plate-link-label').textContent = tab.dataset.settings;
    replay.disabled = false;
    if (reduced.matches) stop();
    else play();
  }

  function previewOnArrival() {
    if (!firstView || !onScreen || document.hidden || !assets.body.image.naturalWidth) return;
    firstView = false;
    if (!reduced.matches) play();
  }

  for (const tab of tabs) {
    const key = tab.dataset.specimen;
    const asset = assets[key];
    tab.disabled = true;
    asset.image = new Image();
    asset.image.onload = () => {
      tab.disabled = false;
      toolbar.hidden = false;
      replay.disabled = !assets[selected].image.naturalWidth;
      if (key === selected || (key === 'body' && !animation)) stop();
      previewOnArrival();
    };
    asset.image.src = 'art/' + asset.file + '.png';
    tab.addEventListener('click', () => select(tab));
  }
  replay.addEventListener('click', play);
  document.addEventListener('visibilitychange', () => {
    if (document.hidden) stop();
    else previewOnArrival();
  });
  reduced.addEventListener('change', () => { if (reduced.matches) stop(); });
  const observer = new IntersectionObserver(([entry]) => {
    onScreen = entry.isIntersecting;
    if (!onScreen) stop();
    else previewOnArrival();
  });
  observer.observe(canvas);
})();
