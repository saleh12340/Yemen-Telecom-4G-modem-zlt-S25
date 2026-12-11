class LightweightCharts {
  drawSignalChart(canvas, samples) {
    if (!canvas) return;
    const ctx = canvas.getContext('2d');
    const dpr = window.devicePixelRatio || 1;
    const rect = canvas.getBoundingClientRect();
    const w = Math.max(260, rect.width || 320);
    const h = Math.max(150, rect.height || 170);
    canvas.width = w * dpr;
    canvas.height = h * dpr;
    ctx.scale(dpr, dpr);
    ctx.clearRect(0, 0, w, h);

    const isDark = document.documentElement.getAttribute('data-theme') === 'dark';
    const gridColor = isDark ? '#293548' : '#e2e8f0';
    const textColor = isDark ? '#94a3b8' : '#64748b';

    if (!samples || samples.length === 0) {
      ctx.fillStyle = textColor;
      ctx.font = '12px sans-serif';
      ctx.textAlign = 'center';
      ctx.fillText('لا توجد قراءات إشارة مسجلة بعد', w / 2, h / 2);
      return;
    }

    const padL = 36;
    const padR = 14;
    const padT = 20;
    const padB = 22;
    const plotW = w - padL - padR;
    const plotH = h - padT - padB;

    // Grid lines (-120 to -60 dBm for RSRP)
    ctx.strokeStyle = gridColor;
    ctx.lineWidth = 1;
    ctx.fillStyle = textColor;
    ctx.font = '10px sans-serif';
    ctx.textAlign = 'right';

    [-60, -80, -100, -120].forEach((val, idx) => {
      const y = padT + (idx / 3) * plotH;
      ctx.beginPath();
      ctx.moveTo(padL, y);
      ctx.lineTo(w - padR, y);
      ctx.stroke();
      ctx.fillText(String(val), padL - 4, y + 3);
    });

    // Legend
    ctx.textAlign = 'left';
    ctx.fillStyle = '#0052cc';
    ctx.fillText('RSRP (dBm)', padL, 12);
    ctx.fillStyle = '#1b873f';
    ctx.fillText('SINR (dB)', padL + 85, 12);

    const stepX = samples.length > 1 ? plotW / (samples.length - 1) : plotW;

    // Plot RSRP line
    ctx.strokeStyle = '#0052cc';
    ctx.lineWidth = 2;
    ctx.beginPath();
    samples.forEach((s, i) => {
      const clamped = Math.max(-120, Math.min(-60, Number(s.rsrp) || -100));
      const x = padL + i * stepX;
      const y = padT + ((-60 - clamped) / 60) * plotH;
      if (i === 0) ctx.moveTo(x, y);
      else ctx.lineTo(x, y);
    });
    ctx.stroke();

    // Plot SINR line (-5 to +30 dB mapped to plotH)
    ctx.strokeStyle = '#1b873f';
    ctx.lineWidth = 2;
    ctx.beginPath();
    samples.forEach((s, i) => {
      const clamped = Math.max(-5, Math.min(30, Number(s.sinr) || 0));
      const x = padL + i * stepX;
      const y = padT + ((30 - clamped) / 35) * plotH;
      if (i === 0) ctx.moveTo(x, y);
      else ctx.lineTo(x, y);
    });
    ctx.stroke();
  }

  drawUsageChart(canvas, history) {
    if (!canvas) return;
    const ctx = canvas.getContext('2d');
    const dpr = window.devicePixelRatio || 1;
    const rect = canvas.getBoundingClientRect();
    const w = Math.max(260, rect.width || 320);
    const h = Math.max(150, rect.height || 170);
    canvas.width = w * dpr;
    canvas.height = h * dpr;
    ctx.scale(dpr, dpr);
    ctx.clearRect(0, 0, w, h);

    const isDark = document.documentElement.getAttribute('data-theme') === 'dark';
    const textColor = isDark ? '#94a3b8' : '#64748b';
    const barColor = isDark ? '#3b82f6' : '#0052cc';

    if (!history || history.length === 0) {
      ctx.fillStyle = textColor;
      ctx.font = '12px sans-serif';
      ctx.textAlign = 'center';
      ctx.fillText('لا يوجد سجل استهلاك محفوظ بعد', w / 2, h / 2);
      return;
    }

    const padL = 32;
    const padR = 12;
    const padT = 18;
    const padB = 26;
    const plotW = w - padL - padR;
    const plotH = h - padT - padB;
    const maxGb = Math.max(1, ...history.map((d) => Number(d.totalGb) || 0));
    const slotW = plotW / history.length;
    const barW = Math.min(28, slotW * 0.55);

    history.forEach((item, idx) => {
      const val = Number(item.totalGb) || 0;
      const barH = (val / maxGb) * plotH;
      const x = padL + idx * slotW + (slotW - barW) / 2;
      const y = padT + plotH - barH;

      ctx.fillStyle = barColor;
      ctx.fillRect(x, y, barW, barH);

      ctx.fillStyle = textColor;
      ctx.font = '10px sans-serif';
      ctx.textAlign = 'center';
      ctx.fillText(val.toFixed(1), x + barW / 2, y - 4);
      ctx.fillText(String(item.date).slice(5), x + barW / 2, h - 8);
    });
  }
}

window.lightweightCharts = new LightweightCharts();
