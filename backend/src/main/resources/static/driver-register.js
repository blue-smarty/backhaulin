(() => {
  const { byId, api, setMessage } = PP;

  function applyRecognizedDetails(text) {
    const fields = [
      ['licenceName', /^[ \t]*(?:full[ \t]+)?name[ \t]*[:#][ \t]*(.+)$/im],
      ['licenceNumber', /^[ \t]*licen[cs]e[ \t]*(?:number|no\.?|#)[ \t]*[:#]?[ \t]*([a-z0-9-]+)[ \t]*$/im],
      ['licenceClass', /^[ \t]*class[ \t]*[:#][ \t]*([a-z0-9, /-]+)$/im],
      ['licenceState', /^[ \t]*(?:issuing[ \t]+)?(?:state|territory)[ \t]*[:#][ \t]*(ACT|NSW|NT|QLD|SA|TAS|VIC|WA)[ \t]*$/im]
    ];
    for (const [id, pattern] of fields) {
      const match = text.match(pattern);
      if (match && !byId(id).value) byId(id).value = id === 'licenceState' ? match[1].toUpperCase() : match[1].trim();
    }
    const expiry = text.match(/^[ \t]*(?:expiry|expires|expiration)(?:[ \t]+date)?[ \t]*[:#][ \t]*(\d{1,2})[\/.-](\d{1,2})[\/.-](\d{4})[ \t]*$/im);
    if (expiry && !byId('licenceExpiry').value) {
      const [, day, month, year] = expiry;
      const candidate = `${year}-${month.padStart(2, '0')}-${day.padStart(2, '0')}`;
      const date = new Date(`${candidate}T00:00:00Z`);
      if (!Number.isNaN(date.getTime()) && date.toISOString().slice(0, 10) === candidate) {
        byId('licenceExpiry').value = candidate;
      }
    }
  }

  byId('scanLicence').addEventListener('click', async () => {
    const file = byId('licenceImage').files[0];
    if (!file || !['image/jpeg', 'image/png', 'image/webp'].includes(file.type) || file.size > 10 * 1024 * 1024) {
      setMessage('scanMessage', 'Choose a JPEG, PNG or WebP image no larger than 10 MB.', 'error');
      return;
    }
    if (!window.Tesseract) {
      setMessage('scanMessage', 'OCR is unavailable. Enter the licence details manually.', 'error');
      return;
    }
    const button = byId('scanLicence');
    button.disabled = true;
    byId('licenceImage').disabled = true;
    byId('ocrText').value = '';
    byId('ocrTextLabel').hidden = true;
    setMessage('scanMessage', 'Reading image on your device. This may take a moment.');
    let worker;
    try {
      worker = await window.Tesseract.createWorker('eng', 1, {
        workerPath: '/ocr/worker.min.js',
        corePath: '/ocr',
        langPath: '/ocr',
        workerBlobURL: false,
        cacheMethod: 'none'
      });
      const { data } = await worker.recognize(file);
      if (!data.text.trim()) {
        setMessage('scanMessage', 'No text was recognized. Try another image or enter the details manually.', 'error');
        return;
      }
      byId('ocrText').value = data.text;
      byId('ocrTextLabel').hidden = false;
      applyRecognizedDetails(data.text);
      setMessage('scanMessage', 'Check any filled fields and copy any missing details below. OCR does not verify a licence.', 'success');
    } catch (error) {
      console.error('Licence OCR failed:', error.message);
      setMessage('scanMessage', 'Could not read the image. Enter the licence details manually.', 'error');
    } finally {
      try {
        if (worker) await worker.terminate();
      } finally {
        byId('licenceImage').value = '';
        byId('licenceImage').disabled = false;
        button.disabled = false;
      }
    }
  });

  byId('driverApplicationForm').addEventListener('submit', async event => {
    event.preventDefault();
    const password = byId('driverPassword').value;
    if (password !== byId('driverConfirm').value) {
      setMessage('applicationMessage', 'Passwords do not match.', 'error');
      return;
    }
    const button = byId('submitDriverApplication');
    button.disabled = true;
    setMessage('applicationMessage', 'Submitting application…');
    try {
      const result = await api('/api/auth/driver-applications', {
        method: 'POST',
        body: JSON.stringify({
          courierId: byId('driverId').value.trim(),
          email: byId('driverEmail').value.trim(),
          password,
          licenceName: byId('licenceName').value.trim(),
          licenceNumber: byId('licenceNumber').value.trim(),
          licenceState: byId('licenceState').value,
          licenceClass: byId('licenceClass').value.trim(),
          licenceExpiry: byId('licenceExpiry').value
        })
      });
      byId('driverApplicationForm').reset();
      byId('ocrText').value = '';
      byId('driverApplicationForm').hidden = true;
      setMessage('applicationMessage', result.message, 'success');
    } catch (error) {
      setMessage('applicationMessage', `Could not submit application: ${error.message}`, 'error');
    } finally {
      byId('driverPassword').value = '';
      byId('driverConfirm').value = '';
      button.disabled = false;
    }
  });
})();
