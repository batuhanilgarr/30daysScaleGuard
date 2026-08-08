function cssVar(name) {
  return getComputedStyle(document.documentElement).getPropertyValue(name).trim();
}

let weightChart = null;

// dates: array of "YYYY-MM-DD" oldest->newest. weights: same-length array of number|null.
export function renderWeightChart(canvas, dates, weights) {
  const labels = dates.map((d) => d.slice(5)); // MM-DD
  const seriesColor = cssVar("--series-1");
  const gridColor = cssVar("--grid-line");
  const inkMuted = cssVar("--ink-muted");
  const inkSecondary = cssVar("--ink-secondary");

  const config = {
    type: "line",
    data: {
      labels,
      datasets: [
        {
          data: weights,
          borderColor: seriesColor,
          backgroundColor: seriesColor,
          borderWidth: 2,
          pointRadius: (ctx) => (ctx.raw == null ? 0 : 3),
          pointHoverRadius: 5,
          spanGaps: true,
          tension: 0.15,
        },
      ],
    },
    options: {
      responsive: true,
      maintainAspectRatio: false,
      plugins: {
        legend: { display: false },
        tooltip: {
          callbacks: {
            label: (ctx) => (ctx.raw == null ? "Veri yok" : `${ctx.raw} kg`),
          },
        },
      },
      scales: {
        x: {
          grid: { color: gridColor },
          ticks: { color: inkMuted, maxTicksLimit: 8 },
        },
        y: {
          grid: { color: gridColor },
          ticks: { color: inkSecondary },
        },
      },
    },
  };

  if (weightChart) {
    weightChart.data = config.data;
    weightChart.update();
    return weightChart;
  }
  weightChart = new Chart(canvas, config);
  return weightChart;
}
