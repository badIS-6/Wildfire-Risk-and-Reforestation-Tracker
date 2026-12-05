/* Dataset loading and aggregation for the browser edition. The calculation
   and CSV column positions intentionally follow DatasetManager.java. */
self.onmessage = async (event) => {
  const { buffer, countryFilter, format } = event.data || {};
  try {
    let csvText;
    if (format === 'zip') {
      importScripts('https://cdnjs.cloudflare.com/ajax/libs/jszip/3.10.1/jszip.min.js');
      const archive = await JSZip.loadAsync(buffer);
      const csvNames = Object.keys(archive.files)
        .filter((name) => !archive.files[name].dir && name.toLowerCase().endsWith('.csv'));
      if (!csvNames.length) throw new Error('The ZIP archive does not contain a CSV file.');
      const selected = archive.file(csvNames[0]);
      csvText = await selected.async('string', (metadata) => {
        self.postMessage({ type: 'unzip-progress', percent: Math.round(metadata.percent || 0) });
      });
    } else {
      csvText = new TextDecoder('utf-8').decode(buffer);
    }

    const target = String(countryFilter || '').trim();
    if (!target) throw new Error('Enter a country name or ISO3 code.');

    const regions = new Map();
    let rowCount = 0;
    let matchedRows = 0;
    let headerSkipped = false;
    let parseError = null;

    const consumeRow = (parts) => {
      if (!headerSkipped) { headerSkipped = true; return; }
      if (!parts || parts.length < 11 || parts.every((part) => !String(part).trim())) return;
      rowCount++;
      if (rowCount % 50000 === 0) {
        self.postMessage({ type: 'parse-progress', rows: rowCount, matchedRows, regions: regions.size });
      }

      const country = String(parts[3] ?? '').trim();
      const iso3 = String(parts[2] ?? '').trim();
      if (country.toLowerCase() !== target.toLowerCase() && iso3.toLowerCase() !== target.toLowerCase()) return;

      const year = Number.parseInt(String(parts[0]).trim(), 10);
      const gid1 = String(parts[4] ?? '').trim();
      const regionName = String(parts[5] ?? '').trim();
      const values = parts.slice(6, 11).map((value) => Number.parseFloat(String(value).trim()));
      if (!Number.isInteger(year) || values.some((value) => !Number.isFinite(value)) || values.some((value) => value < 0)) {
        parseError = `Malformed numeric data in a matching CSV row (row ${rowCount + 1}).`;
        return;
      }
      if (!gid1 || !regionName || !country) return;

      let area = regions.get(gid1);
      if (!area) {
        area = {
          areaId: gid1,
          regionName,
          countryName: country,
          forestBurnedHa: 0,
          savannasBurnedHa: 0,
          shrublandsBurnedHa: 0,
          croplandsBurnedHa: 0,
          otherBurnedHa: 0,
          yearlyBurnedHa: {},
          zoneType: 'FOREST',
          temperatureC: 22,
          humidityPct: 50,
          vegetationDryness: 3.5
        };
        regions.set(gid1, area);
      }

      const keys = ['forestBurnedHa', 'savannasBurnedHa', 'shrublandsBurnedHa', 'croplandsBurnedHa', 'otherBurnedHa'];
      let rowTotal = 0;
      for (let i = 0; i < keys.length; i++) {
        area[keys[i]] += values[i];
        rowTotal += values[i];
      }
      area.yearlyBurnedHa[year] = (area.yearlyBurnedHa[year] || 0) + rowTotal;
      matchedRows++;
    };

    // Process one record at a time to avoid allocating a million-row array.
    let row = [];
    let field = '';
    let inQuotes = false;
    for (let i = 0; i < csvText.length; i++) {
      const ch = csvText[i];
      if (ch === '"') {
        if (inQuotes && csvText[i + 1] === '"') { field += '"'; i++; }
        else inQuotes = !inQuotes;
      } else if (ch === ',' && !inQuotes) {
        row.push(field); field = '';
      } else if ((ch === '\n' || ch === '\r') && !inQuotes) {
        if (ch === '\r' && csvText[i + 1] === '\n') i++;
        row.push(field); field = '';
        consumeRow(row); row = [];
        if (parseError) break;
      } else {
        field += ch;
      }
    }
    if (!parseError && (field.length || row.length)) {
      row.push(field);
      consumeRow(row);
    }
    if (parseError) throw new Error(parseError);
    if (!regions.size) throw new Error(`No records found for country: ${target}. Check the country name or ISO3 code.`);

    const areas = Array.from(regions.values());
    self.postMessage({
      type: 'done',
      areas,
      loadedCountry: areas[0].countryName,
      matchedRows,
      regionCount: areas.length
    });
  } catch (error) {
    self.postMessage({ type: 'error', message: error && error.message ? error.message : String(error) });
  }
};
