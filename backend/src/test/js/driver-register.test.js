const { test } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

function setup(text) {
  const ids = ['scanLicence', 'licenceImage', 'ocrText', 'ocrTextLabel', 'scanMessage',
    'licenceName', 'licenceNumber', 'licenceClass', 'licenceState', 'licenceExpiry',
    'driverApplicationForm', 'driverId', 'driverEmail', 'driverPassword', 'driverConfirm',
    'submitDriverApplication', 'applicationMessage'];
  const elements = Object.fromEntries(ids.map(id => [id, {
    value: '', hidden: false, disabled: false,
    addEventListener(type, handler) { this[type] = handler; }
  }]));
  elements.licenceImage.files = [{ type: 'image/png', size: 100 }];
  elements.driverApplicationForm.reset = () => {};
  const requests = [];
  let terminated = false;
  const window = { Tesseract: { createWorker: async () => ({
    recognize: async () => ({ data: { text } }),
    terminate: async () => { terminated = true; }
  }) } };
  const pp = {
    byId: id => elements[id],
    api: async (url, options) => { requests.push({ url, body: JSON.parse(options.body) }); return { message: 'Submitted' }; },
    setMessage: (id, value) => { elements[id].textContent = value; }
  };
  const source = fs.readFileSync(path.join(__dirname, '../../main/resources/static/driver-register.js'), 'utf8');
  vm.runInNewContext(source, { PP: pp, window, console, Date });
  return { elements, requests, terminated: () => terminated };
}

test('OCR fills recognized labels without overwriting entered values or uploading the image', async () => {
  const { elements, requests, terminated } = setup(
    'NAME: Example Driver\nLICENCE NUMBER: 12345\nSTATE: NSW\nCLASS: HC\nEXPIRY: 31/12/2030');
  elements.licenceName.value = 'Corrected Name';
  await elements.scanLicence.click();
  assert.equal(elements.licenceName.value, 'Corrected Name');
  assert.equal(elements.licenceNumber.value, '12345');
  assert.equal(elements.licenceState.value, 'NSW');
  assert.equal(elements.licenceClass.value, 'HC');
  assert.equal(elements.licenceExpiry.value, '2030-12-31');
  assert.equal(requests.length, 0);
  assert.equal(terminated(), true);
});

test('invalid OCR dates are not filled and registration submits only reviewed fields', async () => {
  const { elements, requests } = setup('EXPIRY: 31/02/2030\nOTHER PRIVATE TEXT');
  await elements.scanLicence.click();
  assert.equal(elements.licenceExpiry.value, '');
  Object.assign(elements.driverId, { value: 'driver-1' });
  elements.driverEmail.value = 'driver@example.invalid';
  elements.driverPassword.value = elements.driverConfirm.value = 'long-password';
  elements.licenceName.value = 'Driver';
  elements.licenceNumber.value = '12345';
  elements.licenceState.value = 'NSW';
  elements.licenceClass.value = 'HC';
  elements.licenceExpiry.value = '2030-12-31';
  await elements.driverApplicationForm.submit({ preventDefault() {} });
  assert.equal(requests[0].url, '/api/auth/driver-applications');
  assert.equal(Object.keys(requests[0].body).length, 8);
  assert.equal(requests[0].body.licenceNumber, '12345');
  assert.equal(JSON.stringify(requests).includes('OTHER PRIVATE TEXT'), false);
  assert.equal(elements.driverPassword.value, '');
});
