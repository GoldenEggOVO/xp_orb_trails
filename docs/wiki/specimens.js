(() => {
  const plate = document.querySelector('.plate');
  const canvas = plate.querySelector('canvas');
  const context = canvas.getContext('2d');
  if (!context) return;

  const specimens = {
    body: {file: 'luna-moth', width: 24, height: 20, columns: 1, pose: 2},
    trail: {file: 'comet-pennant', width: 56, height: 14, columns: 1, pose: 4},
    pickup: {file: 'paper-peony', width: 32, height: 32, columns: 4, pose: 4}
  };
  const switches = plate.querySelector('.plate-switch');
  const buttons = [...switches.querySelectorAll('button')];
  const reducedMotion = matchMedia('(prefers-reduced-motion: reduce)');
  let selected = 'body';
  let timer;

  function draw(pose) {
    const asset = specimens[selected];
    context.clearRect(0, 0, canvas.width, canvas.height);
    context.imageSmoothingEnabled = false;
    context.lineWidth = 1;
    context.strokeStyle = '#30454a';
    context.beginPath();
    for (let x = 8.5; x < canvas.width; x += 24) {
      context.moveTo(x, 7);
      context.lineTo(x, 137);
    }
    for (let y = 12.5; y < canvas.height; y += 24) {
      context.moveTo(8, y);
      context.lineTo(360, y);
    }
    context.stroke();
    function stamp(frame, x, y, scale, opacity) {
      context.globalAlpha = opacity;
      const width = asset.width * scale;
      const height = asset.height * scale;
      context.drawImage(asset.image, frame % asset.columns * asset.width,
        Math.floor(frame / asset.columns) * asset.height, asset.width, asset.height,
        Math.round(x - width / 2), Math.round(y - height / 2), width, height);
    }
    if (selected === 'body') {
      stamp(pose, 184, 73, 6, 1);
    } else if (selected === 'trail') {
      context.strokeStyle = '#79998e';
      context.setLineDash([2, 4]);
      context.beginPath();
      context.moveTo(19, 107);
      context.bezierCurveTo(96, 105, 162, 27, 254, 61);
      context.stroke();
      context.setLineDash([]);
      stamp((pose + 6) % 8, 47, 103, 1, 0.38);
      stamp((pose + 7) % 8, 111, 81, 1, 0.64);
      stamp(pose, 244, 66, 3, 1);
    } else {
      stamp(1, 54, 72, 2, 1);
      stamp(pose, 172, 72, 4, 1);
      stamp(6, 301, 72, 3, 1);
    }
    plate.classList.add('drawn');
  }

  function display(button, animate) {
    clearTimeout(timer);
    const key = button.dataset.specimen;
    selected = key;
    for (const tab of buttons) tab.setAttribute('aria-pressed', String(tab === button));
    plate.dataset.active = key;
    plate.querySelector('.plate-name').textContent = button.dataset.title;
    plate.querySelector('[data-size-label]').textContent = button.dataset.size;
    plate.querySelector('.plate-link').href = '#' + button.dataset.chapter;
    const asset = specimens[key];
    if (!asset.image.complete || !asset.image.naturalWidth) return;
    let step = 0;
    function frame() {
      const moving = animate && !reducedMotion.matches && step < 8;
      draw(moving ? step : asset.pose);
      if (moving) {
        step += 1;
        timer = setTimeout(frame, 110);
      }
    }
    frame();
  }

  for (const button of buttons) {
    const key = button.dataset.specimen;
    const asset = specimens[key];
    button.disabled = true;
    asset.image = new Image();
    asset.image.onload = () => {
      button.disabled = false;
      switches.hidden = false;
      if (key === selected) display(button, false);
    };
    asset.image.src = 'art/' + asset.file + '.png';
    button.addEventListener('click', () => display(button, true));
  }
})();
