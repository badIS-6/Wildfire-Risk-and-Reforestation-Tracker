'use strict';

const DATA_ARCHIVE = './data/MCD64A1_burned_area_full_dataset_2002_2025.zip';
const STORAGE_PREFIX = 'wildfire-tracker-browser-v1:';
const RISK_COLORS = { LOW: '#2d6a4f', MODERATE: '#eabf35', HIGH: '#ea580c', EXTREME: '#b91c1c' };
const RISK_THRESHOLDS = { MODERATE: 25, HIGH: 50, EXTREME: 75 };

let areas = [];
let loadedCountry = '';
let analystName = '';
let organization = '';
let activeWorker = null;
let toastTimer = null;
let activeModalZone = null;

const $ = (selector) => document.querySelector(selector);
const $$ = (selector) => Array.from(document.querySelectorAll(selector));

function escapeHtml(value) {
  return String(value ?? '').replace(/[&<>"']/g, (character) => ({
    '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;'
  })[character]);
}

function number(value) { return Number.isFinite(Number(value)) ? Number(value) : 0; }
function formatNumber(value, digits = 1) {
  return number(value).toLocaleString(undefined, { maximumFractionDigits: digits, minimumFractionDigits: digits });
}
function totalBurned(area) {
  return number(area.forestBurnedHa) + number(area.savannasBurnedHa) + number(area.shrublandsBurnedHa)
    + number(area.croplandsBurnedHa) + number(area.otherBurnedHa);
}
function historicalIntensity(area) { return Math.min(100, 15 * Math.log(1 + totalBurned(area))); }
function clamp(value) { return Math.max(0, Math.min(100, value)); }

// These equations and thresholds mirror MonitoredArea, ForestZone and ReforestationZone.
function calculateRiskScore(area) {
  const historical = historicalIntensity(area);
  if (area.zoneType === 'REFORESTATION') {
    const survivalRate = area.treesPlanted > 0 ? (area.treesSurvived / area.treesPlanted) * 100 : 0;
    return clamp((0.50 * historical) + (0.50 * (100 - survivalRate)));
  }
  const temperatureNorm = clamp(((number(area.temperatureC) - 10) / 35) * 100);
  return clamp((0.35 * historical) + (0.25 * temperatureNorm)
    + (0.20 * (100 - number(area.humidityPct))) + (0.20 * (10 * number(area.vegetationDryness))));
}
function riskLevel(area) {
  const score = calculateRiskScore(area);
  if (score >= RISK_THRESHOLDS.EXTREME) return 'EXTREME';
  if (score >= RISK_THRESHOLDS.HIGH) return 'HIGH';
  if (score >= RISK_THRESHOLDS.MODERATE) return 'MODERATE';
  return 'LOW';
}
function requiresAlert(area) { return calculateRiskScore(area) >= RISK_THRESHOLDS.HIGH; }
function survivalRate(area) {
  return area.treesPlanted > 0 ? (number(area.treesSurvived) / number(area.treesPlanted)) * 100 : 0;
}

function showToast(message) {
  const toast = $('#toast');
  toast.textContent = message;
  toast.classList.add('show');
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => toast.classList.remove('show'), 3200);
}

function setLoadProgress(percent, message) {
  $('#load-progress').hidden = false;
  $('#progress-fill').style.width = `${Math.max(0, Math.min(100, percent))}%`;
  $('#load-status').textContent = message;
}

function showLoadError(message) {
  $('#load-error').textContent = message;
  $('#load-button').disabled = false;
  $('#load-button').textContent = 'Try loading again';
}

function getFormIdentity() {
  analystName = $('#analyst-name').value.trim();
  organization = $('#organization').value.trim();
  if (!analystName || !organization) {
    showLoadError('Enter the analyst name and organization before loading the data.');
    return false;
  }
  return true;
}

async function fetchDatasetArchive() {
  setLoadProgress(5, 'Connecting to the repository dataset…');
  const response = await fetch(DATA_ARCHIVE, { cache: 'no-cache' });
  if (!response.ok) throw new Error(`Dataset request failed (${response.status}). Use the ZIP/CSV file selector below to load it manually.`);
  const total = Number(response.headers.get('content-length')) || 0;
  if (!response.body || !response.body.getReader) {
    const buffer = await response.arrayBuffer();
    setLoadProgress(35, 'Dataset downloaded. Preparing archive…');
    return buffer;
  }
  const reader = response.body.getReader();
  const chunks = [];
  let received = 0;
  while (true) {
    const { done, value } = await reader.read();
    if (done) break;
    chunks.push(value);
    received += value.length;
    const downloadProgress = total ? 5 + Math.round((received / total) * 30) : 20;
    setLoadProgress(downloadProgress, total
      ? `Downloading dataset… ${(received / 1048576).toFixed(1)} / ${(total / 1048576).toFixed(1)} MB`
      : `Downloading dataset… ${(received / 1048576).toFixed(1)} MB`);
  }
  const buffer = new Uint8Array(received);
  let offset = 0;
  for (const chunk of chunks) { buffer.set(chunk, offset); offset += chunk.length; }
  return buffer.buffer;
}

function runDatasetWorker(buffer, format, country) {
  return new Promise((resolve, reject) => {
    if (activeWorker) activeWorker.terminate();
    let worker;
    try { worker = new Worker('./data-worker.js'); }
    catch (error) { reject(new Error(`Could not start the dataset worker: ${error.message}`)); return; }
    activeWorker = worker;
    worker.onmessage = (event) => {
      const message = event.data || {};
      if (message.type === 'unzip-progress') {
        setLoadProgress(35 + Math.round(message.percent * 0.3), `Extracting dataset… ${message.percent}%`);
      } else if (message.type === 'parse-progress') {
        setLoadProgress(68, `Reading records… ${message.rows.toLocaleString()} rows scanned, ${message.regions.toLocaleString()} regions found`);
      } else if (message.type === 'done') {
        worker.terminate();
        if (activeWorker === worker) activeWorker = null;
        resolve(message);
      } else if (message.type === 'error') {
        worker.terminate();
        if (activeWorker === worker) activeWorker = null;
        reject(new Error(message.message));
      }
    };
    worker.onerror = (event) => {
      worker.terminate();
      if (activeWorker === worker) activeWorker = null;
      reject(new Error(event.message || 'The dataset worker failed.'));
    };
    worker.postMessage({ buffer, format, countryFilter: country }, [buffer]);
  });
}

async function loadDataset(country, file = null) {
  $('#load-error').textContent = '';
  $('#load-button').disabled = true;
  $('#load-button').textContent = 'Loading…';
  setLoadProgress(2, 'Preparing dataset…');
  try {
    let buffer;
    let format;
    if (file) {
      setLoadProgress(8, `Reading ${file.name}…`);
      buffer = await file.arrayBuffer();
      format = file.name.toLowerCase().endsWith('.zip') ? 'zip' : 'csv';
    } else {
      buffer = await fetchDatasetArchive();
      format = 'zip';
    }
    setLoadProgress(40, format === 'zip' ? 'Extracting and aggregating satellite records…' : 'Aggregating CSV records…');
    const result = await runDatasetWorker(buffer, format, country);
    loadedCountry = result.loadedCountry;
    areas = restoreSavedState(loadedCountry, result.areas);
    saveCurrentState();
    $('#loading-screen').hidden = true;
    $('#app-shell').hidden = false;
    updateIdentity();
    renderAll();
    showToast(`Loaded ${areas.length.toLocaleString()} regions for ${loadedCountry}.`);
  } catch (error) {
    showLoadError(`${error.message} The original ZIP is available in the repository's data folder.`);
    $('#load-progress').hidden = true;
  } finally {
    $('#load-button').disabled = false;
    $('#load-button').textContent = 'Load dataset and open tracker';
  }
}

function restoreSavedState(country, freshAreas) {
  const key = STORAGE_PREFIX + country.toLowerCase();
  try {
    const saved = localStorage.getItem(key);
    if (saved) {
      const parsed = JSON.parse(saved);
      if (Array.isArray(parsed)) return parsed;
    }
  } catch (error) {
    console.warn('Saved tracker data could not be restored:', error);
  }
  return freshAreas;
}

function saveCurrentState() {
  if (!loadedCountry) return;
  try { localStorage.setItem(STORAGE_PREFIX + loadedCountry.toLowerCase(), JSON.stringify(areas)); }
  catch (error) { console.warn('Could not save tracker changes in this browser:', error); }
}

function updateIdentity() {
  $('#sidebar-country').textContent = loadedCountry;
  $('#overview-country').textContent = `${loadedCountry} overview`;
  $('#report-country').textContent = loadedCountry;
  $('#header-analyst').textContent = analystName;
  $('#header-organization').textContent = organization;
  $('#analyst-avatar').textContent = analystName.slice(0, 1).toUpperCase();
}

function renderAll() {
  renderMetrics();
  renderYearlyChart();
  renderRiskDistribution();
  renderTopRegions();
  renderAlertPreview();
  renderZoneTable();
  renderAlerts();
}

function renderMetrics() {
  const alerts = areas.filter(requiresAlert);
  const reforestation = areas.filter((area) => area.zoneType === 'REFORESTATION');
  const total = areas.reduce((sum, area) => sum + totalBurned(area), 0);
  const averageSurvival = reforestation.length
    ? reforestation.reduce((sum, area) => sum + survivalRate(area), 0) / reforestation.length : null;
  const metrics = [
    ['Monitored regions', areas.length.toLocaleString(), 'Imported administrative regions', '⌖'],
    ['Critical alerts', alerts.length.toLocaleString(), 'High or extreme risk (≥ 50)', '!'],
    ['Total burned area', `${formatNumber(total, 0)} ha`, 'Cumulative burned area', '↗'],
    ['Tree survival', averageSurvival === null ? '—' : `${formatNumber(averageSurvival)}%`, reforestation.length ? `${reforestation.length} campaigns recorded` : 'No campaigns recorded', '♧']
  ];
  $('#metric-grid').innerHTML = metrics.map(([label, value, foot, symbol]) => `
    <article class="metric-card"><div class="metric-head"><span>${label}</span><span class="metric-symbol">${symbol}</span></div>
    <div class="metric-value">${value}</div><div class="metric-foot">${foot}</div></article>`).join('');
}

function yearlyTotals() {
  const totals = {};
  for (const area of areas) {
    for (const [year, value] of Object.entries(area.yearlyBurnedHa || {})) totals[year] = (totals[year] || 0) + number(value);
  }
  return Object.entries(totals).sort((a, b) => Number(a[0]) - Number(b[0]));
}

function renderYearlyChart() {
  const entries = yearlyTotals();
  const max = Math.max(1, ...entries.map((entry) => entry[1]));
  $('#yearly-chart').innerHTML = entries.map(([year, value]) => {
    const height = Math.max(1, (value / max) * 100);
    return `<div class="year-bar-wrap" title="${year}: ${formatNumber(value, 0)} ha"><div class="year-bar" style="height:${height}%"></div><small>${year}</small></div>`;
  }).join('') || '<p class="muted">No annual records are available.</p>';
}

function renderRiskDistribution() {
  const levels = ['LOW', 'MODERATE', 'HIGH', 'EXTREME'];
  const counts = Object.fromEntries(levels.map((level) => [level, 0]));
  for (const area of areas) counts[riskLevel(area)]++;
  $('#risk-distribution').innerHTML = levels.map((level) => {
    const count = counts[level];
    const width = areas.length ? (count / areas.length) * 100 : 0;
    return `<div><div class="risk-row-head"><span class="risk-label"><i class="risk-dot" style="background:${RISK_COLORS[level]}"></i>${level}</span><strong>${count.toLocaleString()} <span class="muted">(${width.toFixed(1)}%)</span></strong></div><div class="risk-track"><span style="width:${width}%;background:${RISK_COLORS[level]}"></span></div></div>`;
  }).join('');
}

function renderTopRegions() {
  const top = [...areas].sort((a, b) => totalBurned(b) - totalBurned(a)).slice(0, 5);
  const max = Math.max(1, ...top.map(totalBurned));
  $('#top-regions').innerHTML = top.map((area) => `<div class="top-region">
    <span class="top-region-name" title="${escapeHtml(area.regionName)}">${escapeHtml(area.regionName)}</span>
    <span class="top-region-track"><span style="width:${(totalBurned(area) / max) * 100}%"></span></span>
    <span class="top-region-value">${formatNumber(totalBurned(area), 0)} ha</span></div>`).join('');
}

function renderAlertPreview() {
  const alerts = areas.filter(requiresAlert).sort((a, b) => calculateRiskScore(b) - calculateRiskScore(a)).slice(0, 4);
  $('#alert-preview').innerHTML = alerts.length ? alerts.map((area) => `<div class="alert-preview-item">
    <span><strong>${escapeHtml(area.regionName)}</strong><br><small>${escapeHtml(area.areaId)} · ${riskLevel(area)}</small></span>
    <strong>${formatNumber(calculateRiskScore(area))}</strong></div>`).join('')
    : '<p class="muted small">No regions currently at HIGH or EXTREME risk.</p>';
}

function riskPill(area) {
  const level = riskLevel(area);
  return `<span class="risk-pill risk-${level.toLowerCase()}">${level}</span>`;
}

function renderZoneTable() {
  const query = $('#zone-search').value.trim().toLowerCase();
  const filtered = areas.filter((area) => area.regionName.toLowerCase().includes(query) || area.areaId.toLowerCase().includes(query));
  $('#zone-count').textContent = `${filtered.length.toLocaleString()} of ${areas.length.toLocaleString()} zones`;
  $('#zone-empty').hidden = filtered.length > 0;
  $('#zone-table-body').innerHTML = filtered.map((area) => {
    const reforested = area.zoneType === 'REFORESTATION';
    const details = reforested ? `${escapeHtml(area.treeSpecies)} · ${formatNumber(survivalRate(area))}% survival`
      : `${formatNumber(area.temperatureC)}°C · ${formatNumber(area.humidityPct, 0)}% humidity`;
    const type = reforested ? 'Reforestation' : 'Forest zone';
    return `<tr>
      <td><strong>${escapeHtml(area.regionName)}</strong><small>${details}</small></td>
      <td>${escapeHtml(area.areaId)}</td><td><span class="type-pill">${type}</span></td>
      <td>${formatNumber(totalBurned(area), 1)} ha</td><td><strong>${formatNumber(calculateRiskScore(area))}</strong></td>
      <td>${riskPill(area)}</td>
      <td><div class="table-actions">${reforested
        ? `<button class="action-button" data-action="details" data-id="${escapeHtml(area.areaId)}">Details</button>`
        : `<button class="action-button" data-action="climate" data-id="${escapeHtml(area.areaId)}">Climate</button><button class="action-button" data-action="reforest" data-id="${escapeHtml(area.areaId)}">Reforest</button>`}
        <button class="action-button danger" data-action="delete" data-id="${escapeHtml(area.areaId)}">Delete</button></div></td>
    </tr>`;
  }).join('');
}

function renderAlerts() {
  const alerts = areas.filter(requiresAlert).sort((a, b) => calculateRiskScore(b) - calculateRiskScore(a));
  const high = alerts.filter((area) => riskLevel(area) === 'HIGH').length;
  const extreme = alerts.filter((area) => riskLevel(area) === 'EXTREME').length;
  $('#alert-summary').innerHTML = [
    ['Total critical alerts', alerts.length], ['High risk', high], ['Extreme risk', extreme]
  ].map(([label, value]) => `<div class="alert-summary-card"><span>${label}</span><strong>${value.toLocaleString()}</strong></div>`).join('');
  $('#alert-list').innerHTML = alerts.length ? alerts.map((area) => {
    const level = riskLevel(area).toLowerCase();
    const detail = area.zoneType === 'REFORESTATION'
      ? `${escapeHtml(area.treeSpecies)} · ${area.treesSurvived}/${area.treesPlanted} trees survived · ${formatNumber(survivalRate(area))}% survival`
      : `${formatNumber(area.temperatureC)}°C temperature · ${formatNumber(area.humidityPct, 0)}% humidity · dryness ${formatNumber(area.vegetationDryness)}/10`;
    return `<article class="alert-card ${level}"><div class="alert-stripe"></div><div><h3>${escapeHtml(area.regionName)} <span class="type-pill">${level.toUpperCase()}</span></h3><p>${escapeHtml(area.areaId)} · ${detail}</p></div><div class="alert-score"><strong>${formatNumber(calculateRiskScore(area))}</strong><small>Risk score / 100</small></div></article>`;
  }).join('') : '<div class="panel empty-state">No regions currently at HIGH or EXTREME risk.</div>';
}

function navigate(view) {
  $$('.nav-item').forEach((button) => button.classList.toggle('active', button.dataset.view === view));
  $$('.view-panel').forEach((panel) => panel.classList.toggle('active', panel.id === `view-${view}`));
  const titles = { overview: 'Overview', zones: 'Monitored zones', alerts: 'Critical alerts', reports: 'Reports & data' };
  $('#view-title').textContent = titles[view] || 'Overview';
  $('#view-eyebrow').textContent = view === 'overview' ? 'MONITORING WORKSPACE' : 'WILDFIRE RISK & RECOVERY';
}

function openModal(title, html, zoneId = null) {
  activeModalZone = zoneId;
  $('#modal-title').textContent = title;
  $('#modal-content').innerHTML = html;
  $('#modal-backdrop').hidden = false;
  const firstInput = $('#modal-content input');
  if (firstInput) firstInput.focus();
}
function closeModal() {
  $('#modal-backdrop').hidden = true;
  $('#modal-content').innerHTML = '';
  activeModalZone = null;
}
function getArea(id) { return areas.find((area) => area.areaId === id); }

function openClimateModal(area) {
  openModal(`Update climate · ${area.regionName}`, `<form id="zone-form" class="modal-form" data-mode="climate">
    <p class="form-help">Daily climate indicators used in the ForestZone risk calculation.</p>
    <div class="form-grid">
      <label>Temperature (°C)<input name="temperatureC" type="number" min="-50" max="65" step="0.1" value="${number(area.temperatureC)}" required></label>
      <label>Relative humidity (%)<input name="humidityPct" type="number" min="0" max="100" step="0.1" value="${number(area.humidityPct)}" required></label>
      <label>Vegetation dryness (0–10)<input name="vegetationDryness" type="number" min="0" max="10" step="0.1" value="${number(area.vegetationDryness)}" required></label>
    </div><p class="form-error" id="form-error"></p>
    <div class="modal-actions"><button class="button button-outline" type="button" data-close-modal>Cancel</button><button class="button button-primary" type="submit">Save climate data</button></div>
  </form>`, area.areaId);
}

function openReforestationModal(area) {
  openModal(`Log reforestation · ${area.regionName}`, `<form id="zone-form" class="modal-form" data-mode="reforest">
    <p class="form-help">Convert this forest zone into a ReforestationZone, retaining its historical burned-area records.</p>
    <label>Tree species<input name="treeSpecies" maxlength="80" placeholder="e.g. Pine" required></label>
    <div class="form-grid">
      <label>Trees planted<input name="treesPlanted" type="number" min="1" step="1" required></label>
      <label>Trees survived<input name="treesSurvived" type="number" min="0" step="1" value="0" required></label>
      <label>Planting year<input name="plantingYear" type="number" min="2000" max="2100" step="1" value="${new Date().getFullYear()}" required></label>
    </div><p class="form-error" id="form-error"></p>
    <div class="modal-actions"><button class="button button-outline" type="button" data-close-modal>Cancel</button><button class="button button-primary" type="submit">Save campaign</button></div>
  </form>`, area.areaId);
}

function openAddZoneModal() {
  openModal('Add custom forest zone', `<form id="zone-form" class="modal-form" data-mode="add">
    <p class="form-help">Add a new ForestZone. The custom zone starts with zero historical burned area.</p>
    <div class="form-grid"><label>Zone ID<input name="areaId" maxlength="60" placeholder="e.g. CUSTOM.1" required></label>
      <label>Region name<input name="regionName" maxlength="100" required></label></div>
    <div class="form-grid">
      <label>Temperature (°C)<input name="temperatureC" type="number" min="-50" max="65" step="0.1" value="22" required></label>
      <label>Humidity (%)<input name="humidityPct" type="number" min="0" max="100" step="0.1" value="50" required></label>
      <label>Vegetation dryness<input name="vegetationDryness" type="number" min="0" max="10" step="0.1" value="3.5" required></label>
    </div><p class="form-error" id="form-error"></p>
    <div class="modal-actions"><button class="button button-outline" type="button" data-close-modal>Cancel</button><button class="button button-primary" type="submit">Add zone</button></div>
  </form>`);
}

function openDetailsModal(area) {
  const details = `<div class="modal-form">
    <div class="form-grid"><div><span class="info-label">Species</span><strong>${escapeHtml(area.treeSpecies)}</strong></div>
      <div><span class="info-label">Planting year</span><strong>${area.plantingYear}</strong></div>
      <div><span class="info-label">Trees planted</span><strong>${number(area.treesPlanted).toLocaleString()}</strong></div>
      <div><span class="info-label">Trees survived</span><strong>${number(area.treesSurvived).toLocaleString()}</strong></div>
      <div><span class="info-label">Survival rate</span><strong>${formatNumber(survivalRate(area))}%</strong></div>
      <div><span class="info-label">Risk score</span><strong>${formatNumber(calculateRiskScore(area))} / 100</strong></div></div>
    <p class="form-help">This matches the original console workflow: campaigns are logged by converting a forest zone and are not edited afterward.</p>
    <div class="modal-actions"><button class="button button-primary" type="button" data-close-modal>Close</button></div></div>`;
  openModal(`Reforestation details · ${area.regionName}`, details, area.areaId);
}

function handleModalSubmit(event) {
  const form = event.target.closest('#zone-form');
  if (!form) return;
  event.preventDefault();
  const values = Object.fromEntries(new FormData(form).entries());
  const mode = form.dataset.mode;
  const error = (message) => { $('#form-error').textContent = message; };
  if (mode === 'climate') {
    const area = getArea(activeModalZone);
    const temp = Number(values.temperatureC), humidity = Number(values.humidityPct), dryness = Number(values.vegetationDryness);
    if (![temp, humidity, dryness].every(Number.isFinite) || temp < -50 || temp > 65 || humidity < 0 || humidity > 100 || dryness < 0 || dryness > 10) {
      error('Temperature, humidity, or dryness is outside the allowed range.'); return;
    }
    area.temperatureC = temp; area.humidityPct = humidity; area.vegetationDryness = dryness;
  } else if (mode === 'reforest') {
    const area = getArea(activeModalZone);
    const planted = Number(values.treesPlanted), survived = Number(values.treesSurvived), year = Number(values.plantingYear);
    if (!values.treeSpecies.trim() || !Number.isInteger(planted) || planted <= 0 || !Number.isInteger(survived) || survived < 0 || survived > planted || !Number.isInteger(year) || year < 2000 || year > 2100) {
      error('Enter a species, a positive planted count, a valid survived count, and a year from 2000 to 2100.'); return;
    }
    Object.assign(area, { zoneType: 'REFORESTATION', treeSpecies: values.treeSpecies.trim(), treesPlanted: planted, treesSurvived: survived, plantingYear: year });
    delete area.temperatureC; delete area.humidityPct; delete area.vegetationDryness;
  } else if (mode === 'add') {
    const areaId = values.areaId.trim(), regionName = values.regionName.trim();
    const temp = Number(values.temperatureC), humidity = Number(values.humidityPct), dryness = Number(values.vegetationDryness);
    if (!areaId || !regionName || areas.some((area) => area.areaId.toLowerCase() === areaId.toLowerCase())) { error('Enter a region and a unique zone ID.'); return; }
    if (![temp, humidity, dryness].every(Number.isFinite) || temp < -50 || temp > 65 || humidity < 0 || humidity > 100 || dryness < 0 || dryness > 10) {
      error('Temperature, humidity, or dryness is outside the allowed range.'); return;
    }
    areas.push({ areaId, regionName, countryName: loadedCountry, forestBurnedHa: 0, savannasBurnedHa: 0,
      shrublandsBurnedHa: 0, croplandsBurnedHa: 0, otherBurnedHa: 0, yearlyBurnedHa: {}, zoneType: 'FOREST',
      temperatureC: temp, humidityPct: humidity, vegetationDryness: dryness });
  }
  saveCurrentState();
  closeModal();
  renderAll();
  showToast(mode === 'add' ? 'Custom forest zone added.' : mode === 'reforest' ? 'Reforestation campaign logged.' : 'Climate metrics updated.');
}

function deleteZone(area) {
  const accepted = window.confirm(`Delete ${area.regionName} (${area.areaId}) from the current monitoring session?`);
  if (!accepted) return;
  areas = areas.filter((item) => item.areaId !== area.areaId);
  saveCurrentState();
  renderAll();
  showToast(`Removed ${area.regionName}.`);
}

function csvEscape(value) {
  const text = String(value ?? '');
  return /[",\n\r]/.test(text) ? `"${text.replace(/"/g, '""')}"` : text;
}
function downloadBlob(blob, filename) {
  const url = URL.createObjectURL(blob);
  const anchor = document.createElement('a');
  anchor.href = url; anchor.download = filename;
  document.body.appendChild(anchor); anchor.click(); anchor.remove();
  setTimeout(() => URL.revokeObjectURL(url), 1500);
}
function exportSummaryCsv() {
  const rows = [['area_id', 'region', 'country', 'zone_type', 'total_burned_ha', 'risk_score', 'risk_level', 'alert', 'details']];
  for (const area of areas) {
    const details = area.zoneType === 'FOREST'
      ? `Temp=${formatNumber(area.temperatureC)}C;Hum=${formatNumber(area.humidityPct)}%;Dry=${formatNumber(area.vegetationDryness)}`
      : `Species=${area.treeSpecies};Planted=${area.treesPlanted};Survived=${area.treesSurvived};Survival=${formatNumber(survivalRate(area))}%`;
    rows.push([area.areaId, area.regionName, area.countryName, area.zoneType === 'FOREST' ? 'Forest Zone' : 'Reforestation Zone',
      totalBurned(area).toFixed(2), calculateRiskScore(area).toFixed(2), riskLevel(area), requiresAlert(area), details]);
  }
  const csv = '\uFEFF' + rows.map((row) => row.map(csvEscape).join(',')).join('\r\n');
  downloadBlob(new Blob([csv], { type: 'text/csv;charset=utf-8' }), `Wildfire_Summary_${safeFilename(loadedCountry)}.csv`);
  showToast('Zone summary CSV downloaded.');
}
function safeFilename(value) { return String(value).replace(/[^a-z0-9_-]+/gi, '_').replace(/^_+|_+$/g, '') || 'Country'; }

function loadImage(path) {
  return new Promise((resolve) => {
    const image = new Image();
    image.onload = () => resolve(image);
    image.onerror = () => resolve(null);
    image.src = path;
  });
}
function drawText(ctx, text, x, y, font, color = '#1d2923') {
  ctx.font = font; ctx.fillStyle = color; ctx.fillText(String(text), x, y);
}
function drawWrappedText(ctx, text, x, y, maxWidth, lineHeight, font, color = '#1d2923', maxLines = 2) {
  ctx.font = font; ctx.fillStyle = color;
  const words = String(text).split(/\s+/);
  let line = '', lineNumber = 0;
  for (const word of words) {
    const candidate = line ? `${line} ${word}` : word;
    if (ctx.measureText(candidate).width > maxWidth && line) {
      ctx.fillText(line, x, y + lineNumber * lineHeight);
      line = word; lineNumber++;
      if (lineNumber >= maxLines - 1) break;
    } else line = candidate;
  }
  if (line && lineNumber < maxLines) ctx.fillText(line, x, y + lineNumber * lineHeight);
}
function drawCanvasImage(ctx, image, x, y, maxWidth, maxHeight) {
  if (!image) return;
  const scale = Math.min(maxWidth / image.width, maxHeight / image.height);
  const width = image.width * scale, height = image.height * scale;
  ctx.drawImage(image, x + (maxWidth - width) / 2, y + (maxHeight - height) / 2, width, height);
}
function drawCanvasKpi(ctx, x, y, w, label, value) {
  ctx.fillStyle = '#ffffff'; ctx.strokeStyle = '#cdd8ce'; ctx.lineWidth = 2;
  ctx.fillRect(x, y, w, 100); ctx.strokeRect(x, y, w, 100);
  drawText(ctx, label, x + 15, y + 31, '16px Arial', '#526159');
  drawText(ctx, value, x + 15, y + 74, 'bold 27px Arial', '#172f23');
}
function drawCartogram(ctx, x, y, width, height) {
  ctx.fillStyle = '#fff'; ctx.strokeStyle = '#b8c2ba'; ctx.lineWidth = 1;
  ctx.fillRect(x, y, width, height); ctx.strokeRect(x, y, width, height);
  if (!areas.length) return;
  const columns = Math.max(1, Math.min(8, Math.ceil(Math.sqrt(areas.length * (width / height)))));
  const gap = 8;
  const tileWidth = Math.floor((width - gap * (columns + 1)) / columns);
  const requiredRows = Math.ceil(areas.length / columns);
  const tileHeight = Math.max(38, Math.min(130, Math.floor((height - gap * (requiredRows + 1)) / requiredRows)));
  const maxRows = Math.max(1, Math.floor((height - gap) / (tileHeight + gap)));
  const displayCount = Math.min(areas.length, columns * maxRows);
  for (let i = 0; i < displayCount; i++) {
    const area = areas[i], row = Math.floor(i / columns), column = i % columns;
    const tx = x + gap + column * (tileWidth + gap), ty = y + gap + row * (tileHeight + gap);
    const level = riskLevel(area), fill = RISK_COLORS[level];
    ctx.fillStyle = fill; ctx.fillRect(tx, ty, tileWidth, tileHeight);
    const textColor = level === 'MODERATE' ? '#1d2923' : '#fff';
    const font = tileHeight > 65 ? 15 : 11;
    drawWrappedText(ctx, `${area.zoneType === 'REFORESTATION' ? '[R] ' : '[F] '}${area.regionName}`, tx + 7, ty + 20, tileWidth - 14, 14, `bold ${font}px Arial`, textColor, 2);
    drawText(ctx, `Risk: ${formatNumber(calculateRiskScore(area))} (${level})`, tx + 7, ty + (tileHeight > 65 ? 49 : 36), `${Math.max(9, font - 2)}px Arial`, textColor);
    if (tileHeight > 85) drawText(ctx, `Burned: ${formatNumber(totalBurned(area), 0)} ha`, tx + 7, ty + 72, '11px Arial', textColor);
  }
  if (displayCount < areas.length) drawText(ctx, `Showing ${displayCount} of ${areas.length} regions in the cartogram`, x + 12, y + height - 10, '12px Arial', '#6e7b72');
}
function drawLegend(ctx, x, y) {
  const levels = ['LOW', 'MODERATE', 'HIGH', 'EXTREME'];
  const labels = ['LOW (0–24)', 'MODERATE (25–49)', 'HIGH (50–74) [ALERT]', 'EXTREME (75–100) [ALERT]'];
  levels.forEach((level, index) => {
    const offset = x + index * 265;
    ctx.fillStyle = RISK_COLORS[level]; ctx.fillRect(offset, y, 20, 20);
    drawText(ctx, labels[index], offset + 28, y + 16, '14px Arial');
  });
  drawText(ctx, '[F] = Forest Zone     [R] = Reforestation Zone', x, y + 43, '13px Arial', '#59675e');
}
function drawYearChart(ctx, x, y, width, height) {
  const entries = yearlyTotals();
  ctx.strokeStyle = '#b8c2ba'; ctx.strokeRect(x, y, width, height);
  if (!entries.length) return;
  const max = Math.max(1, ...entries.map((entry) => entry[1]));
  const left = 100, top = 28, bottom = 55, right = 25;
  const plotW = width - left - right, plotH = height - top - bottom;
  ctx.strokeStyle = '#242f28'; ctx.lineWidth = 2;
  ctx.beginPath(); ctx.moveTo(x + left, y + top); ctx.lineTo(x + left, y + top + plotH); ctx.lineTo(x + left + plotW, y + top + plotH); ctx.stroke();
  for (let i = 0; i <= 4; i++) {
    const gy = y + top + plotH - (plotH * i / 4);
    ctx.strokeStyle = '#e0e7e0'; ctx.lineWidth = 1; ctx.beginPath(); ctx.moveTo(x + left, gy); ctx.lineTo(x + left + plotW, gy); ctx.stroke();
    drawText(ctx, formatNumber(max * i / 4, 0), x + 10, gy + 5, '12px Arial', '#58665d');
  }
  const slot = plotW / entries.length, barWidth = Math.max(8, Math.min(25, slot - 7));
  entries.forEach(([year, value], i) => {
    const barHeight = (value / max) * plotH;
    ctx.fillStyle = i % 3 === 2 ? '#2d6a4f' : '#e85d04';
    ctx.fillRect(x + left + i * slot + (slot - barWidth) / 2, y + top + plotH - barHeight, barWidth, barHeight);
    if (i % 2 === 0 || entries.length <= 12) drawText(ctx, year, x + left + i * slot - 2, y + top + plotH + 25, '11px Arial', '#344238');
  });
}
function getLandCoverTotals() {
  const keys = ['forestBurnedHa', 'savannasBurnedHa', 'shrublandsBurnedHa', 'croplandsBurnedHa', 'otherBurnedHa'];
  const labels = ['Forest', 'Savannas', 'Shrublands', 'Croplands', 'Other'];
  return labels.map((label, index) => [label, areas.reduce((sum, area) => sum + number(area[keys[index]]), 0)]);
}
function drawLandCover(ctx, x, y, width, height) {
  const totals = getLandCoverTotals();
  ctx.strokeStyle = '#b8c2ba'; ctx.strokeRect(x, y, width, height);
  const max = Math.max(1, ...totals.map((entry) => entry[1]));
  const palette = ['#2d6a4f', '#d97706', '#ea580c', '#2563eb', '#6b7280'];
  const rowHeight = (height - 30) / totals.length, labelWidth = 170, maxBarWidth = width - labelWidth - 180;
  totals.forEach(([label, value], index) => {
    const rowY = y + 18 + index * rowHeight, barWidth = Math.max(4, (value / max) * maxBarWidth);
    drawText(ctx, label, x + 18, rowY + 24, 'bold 15px Arial');
    ctx.fillStyle = palette[index]; ctx.fillRect(x + labelWidth, rowY + 5, barWidth, 25);
    drawText(ctx, `${formatNumber(value)} ha`, x + labelWidth + barWidth + 12, rowY + 23, '14px Arial');
  });
}
function drawSummaryTable(ctx, x, y, width, height) {
  ctx.strokeStyle = '#25342a'; ctx.strokeRect(x, y, width, height);
  const headerHeight = 40, columns = [x + 15, x + 270, x + 460, x + 635];
  drawText(ctx, 'Region', columns[0], y + 26, 'bold 15px Arial');
  drawText(ctx, 'Type', columns[1], y + 26, 'bold 15px Arial');
  drawText(ctx, 'Risk score', columns[2], y + 26, 'bold 15px Arial');
  drawText(ctx, 'Status / details', columns[3], y + 26, 'bold 15px Arial');
  ctx.beginPath(); ctx.moveTo(x, y + headerHeight); ctx.lineTo(x + width, y + headerHeight); ctx.stroke();
  let rows = areas.filter((area) => requiresAlert(area) || area.zoneType === 'REFORESTATION');
  if (!rows.length) rows = areas.slice(0, 12);
  const rowHeight = 38, maxRows = Math.min(rows.length, Math.floor((height - headerHeight) / rowHeight));
  for (let i = 0; i < maxRows; i++) {
    const area = rows[i], rowY = y + headerHeight + i * rowHeight;
    drawText(ctx, area.regionName.slice(0, 32), columns[0], rowY + 24, '14px Arial');
    drawText(ctx, area.zoneType === 'REFORESTATION' ? 'Reforestation' : 'Forest', columns[1], rowY + 24, '14px Arial');
    drawText(ctx, `${formatNumber(calculateRiskScore(area))} (${riskLevel(area)})`, columns[2], rowY + 24, '14px Arial');
    const detail = area.zoneType === 'REFORESTATION'
      ? `${area.treeSpecies} · survival ${formatNumber(survivalRate(area))}% (${area.treesSurvived}/${area.treesPlanted})`
      : `T=${formatNumber(area.temperatureC)}°C, H=${formatNumber(area.humidityPct, 0)}%, Dry=${formatNumber(area.vegetationDryness)} · ${requiresAlert(area) ? 'ALERT' : 'Normal'}`;
    drawText(ctx, detail.slice(0, 67), columns[3], rowY + 24, '13px Arial');
    if (i < maxRows - 1) { ctx.strokeStyle = '#d5ddd6'; ctx.beginPath(); ctx.moveTo(x, rowY + rowHeight); ctx.lineTo(x + width, rowY + rowHeight); ctx.stroke(); }
  }
}

async function exportPdfReport() {
  if (!window.jspdf || !window.jspdf.jsPDF) {
    showToast('The PDF library could not be loaded. Check the internet connection and retry.');
    return;
  }
  const button = $('#export-pdf');
  button.disabled = true; button.textContent = 'Generating report…';
  try {
    const [headerImage, logo] = await Promise.all([loadImage('./data/Wildfire.jpg'), loadImage('./data/MSE_logo.jpg')]);
    const width = 1240, height = 1754, margin = 60, contentWidth = width - margin * 2;
    const canvas = document.createElement('canvas'); canvas.width = width; canvas.height = height;
    const ctx = canvas.getContext('2d');

    // Page 1 — report cover, KPIs and risk cartogram.
    ctx.fillStyle = '#fff'; ctx.fillRect(0, 0, width, height);
    let currentY = 38;
    if (headerImage) { drawCanvasImage(ctx, headerImage, margin, currentY, contentWidth, 180); currentY += 205; }
    else currentY += 15;
    drawText(ctx, new Date().toISOString().slice(0, 10), margin, currentY, '17px Arial', '#555f58'); currentY += 48;
    drawText(ctx, `Wildfire Risk and Reforestation in ${loadedCountry}`, margin, currentY, 'bold 36px Arial'); currentY += 34;
    drawText(ctx, `${analystName}  |  ${organization}`, margin, currentY, 'bold 19px Arial'); currentY += 35;
    ctx.strokeStyle = '#222'; ctx.lineWidth = 2; ctx.beginPath(); ctx.moveTo(margin, currentY); ctx.lineTo(width - margin, currentY); ctx.stroke(); currentY += 26;

    const alerts = areas.filter(requiresAlert).length;
    const reforested = areas.filter((area) => area.zoneType === 'REFORESTATION');
    const total = areas.reduce((sum, area) => sum + totalBurned(area), 0);
    const avgSurvival = reforested.length ? reforested.reduce((sum, area) => sum + survivalRate(area), 0) / reforested.length : null;
    const cardWidth = (contentWidth - 60) / 4;
    drawCanvasKpi(ctx, margin, currentY, cardWidth, 'Monitored regions', String(areas.length));
    drawCanvasKpi(ctx, margin + cardWidth + 20, currentY, cardWidth, 'Critical alerts', String(alerts));
    drawCanvasKpi(ctx, margin + 2 * (cardWidth + 20), currentY, cardWidth, 'Total burned (ha)', formatNumber(total, 0));
    drawCanvasKpi(ctx, margin + 3 * (cardWidth + 20), currentY, cardWidth, 'Avg tree survival', avgSurvival === null ? 'None' : `${formatNumber(avgSurvival)}%`);
    currentY += 135;
    drawText(ctx, 'Regional Wildfire Risk Heat-Map (Spatial Cartogram)', margin, currentY, 'bold 23px Arial'); currentY += 18;
    const legendHeight = 78, mapHeight = height - currentY - legendHeight - 52;
    drawCartogram(ctx, margin, currentY, contentWidth, mapHeight);
    drawLegend(ctx, margin, currentY + mapHeight + 21);

    const page1 = canvas.toDataURL('image/jpeg', 0.92);

    // Page 2 — the historical analytics and summary sections from PdfReportGenerator.java.
    ctx.fillStyle = '#fff'; ctx.fillRect(0, 0, width, height);
    drawText(ctx, `Historical Analytics & Action Summary - ${loadedCountry}`, margin, 80, 'bold 29px Arial');
    ctx.strokeStyle = '#222'; ctx.lineWidth = 2; ctx.beginPath(); ctx.moveTo(margin, 98); ctx.lineTo(width - margin, 98); ctx.stroke();
    drawText(ctx, '1. Annual Burned Area Trend (2002–2025)', margin, 140, 'bold 21px Arial');
    drawYearChart(ctx, margin, 158, contentWidth, 330);
    drawText(ctx, '2. Cumulative Burned Area by Land-Cover Type', margin, 535, 'bold 21px Arial');
    drawLandCover(ctx, margin, 553, contentWidth, 265);
    drawText(ctx, '3. Critical Alerts & Reforestation Campaigns', margin, 865, 'bold 21px Arial');
    drawSummaryTable(ctx, margin, 885, contentWidth, 565);
    const aboutY = 1485, aboutHeight = 215;
    ctx.fillStyle = '#fff'; ctx.strokeStyle = '#26342b'; ctx.lineWidth = 2; ctx.fillRect(margin, aboutY, contentWidth, aboutHeight); ctx.strokeRect(margin, aboutY, contentWidth, aboutHeight);
    drawText(ctx, 'Data Source & Software Information', margin + 20, aboutY + 32, 'bold 18px Arial');
    drawText(ctx, 'Wildfire data source: MCD64A1 Burned Area Full Dataset (2002–2025)', margin + 20, aboutY + 62, '14px Arial');
    drawText(ctx, 'Engineered by: Badis Zammouri & Mohamed Chandoul (Manouba School of Engineering)', margin + 20, aboutY + 90, '14px Arial');
    drawText(ctx, 'Emails: badiszammouri2007@gmail.com  |  mohamedchandoul71@gmail.com', margin + 20, aboutY + 118, '14px Arial');
    drawText(ctx, 'Project Repository: github.com/badIS-6/Wildfire-Risk-and-Reforestation-Tracker', margin + 20, aboutY + 146, '13px Arial');
    if (logo) drawCanvasImage(ctx, logo, width - margin - 185, aboutY + 55, 160, 125);
    const page2 = canvas.toDataURL('image/jpeg', 0.92);

    const { jsPDF } = window.jspdf;
    const pdf = new jsPDF({ orientation: 'portrait', unit: 'mm', format: 'a4', compress: true });
    pdf.addImage(page1, 'JPEG', 0, 0, 210, 297, undefined, 'FAST');
    pdf.addPage('a4', 'portrait');
    pdf.addImage(page2, 'JPEG', 0, 0, 210, 297, undefined, 'FAST');
    pdf.save(`Wildfire_Report_${safeFilename(loadedCountry)}_${safeFilename(analystName)}.pdf`);
    showToast('Two-page wildfire assessment report generated.');
  } catch (error) {
    console.error(error);
    showToast(`PDF export failed: ${error.message}`);
  } finally {
    button.disabled = false; button.textContent = 'Generate PDF report';
  }
}

function init() {
  $('#start-form').addEventListener('submit', (event) => {
    event.preventDefault();
    if (!getFormIdentity()) return;
    loadDataset($('#country-filter').value.trim());
  });
  $('#dataset-file').addEventListener('change', (event) => {
    const file = event.target.files && event.target.files[0];
    if (!file) return;
    if (!getFormIdentity()) return;
    loadDataset($('#country-filter').value.trim(), file);
  });
  $$('.nav-item').forEach((button) => button.addEventListener('click', () => navigate(button.dataset.view)));
  document.addEventListener('click', (event) => {
    const go = event.target.closest('[data-go]');
    if (go) navigate(go.dataset.go);
    const close = event.target.closest('[data-close-modal]');
    if (close) closeModal();
    const action = event.target.closest('[data-action]');
    if (action) {
      const area = getArea(action.dataset.id);
      if (!area) return;
      if (action.dataset.action === 'climate') openClimateModal(area);
      if (action.dataset.action === 'reforest') openReforestationModal(area);
      if (action.dataset.action === 'details') openDetailsModal(area);
      if (action.dataset.action === 'delete') deleteZone(area);
    }
  });
  $('#zone-search').addEventListener('input', renderZoneTable);
  $('#add-zone-button').addEventListener('click', openAddZoneModal);
  $('#modal-close').addEventListener('click', closeModal);
  $('#modal-backdrop').addEventListener('click', (event) => { if (event.target === $('#modal-backdrop')) closeModal(); });
  $('#modal-content').addEventListener('submit', handleModalSubmit);
  $('#switch-country').addEventListener('click', () => {
    $('#app-shell').hidden = true;
    $('#loading-screen').hidden = false;
    $('#analyst-name').value = analystName;
    $('#organization').value = organization;
    $('#country-filter').value = loadedCountry;
    $('#load-error').textContent = '';
    $('#load-progress').hidden = true;
  });
  $('#export-csv').addEventListener('click', exportSummaryCsv);
  $('#export-pdf').addEventListener('click', exportPdfReport);
}

document.addEventListener('DOMContentLoaded', init);
