const {test} = require('node:test');
const assert = require('node:assert/strict');
const {createHarness} = require('./support.cjs');

test('station comment survives partial station updates and operator completion and can be cleared', () => {
  const app = createHarness();
  const station = app.sheets.coffee_station.object();
  const comment = 'Ключ у охраны\nПривезти дополнительные крышки';
  const put = data => app.call('POST', {action: 'upsert', entity: 'coffee_station', data});
  assert.equal(put({id: station.id, comment, updatedAt: '2026-12-26T10:00:00Z'}).success, true);
  assert.equal(put({id: station.id, name: 'Updated', updatedAt: '2026-12-26T11:00:00Z'}).success, true);
  assert.equal(app.call('GET', {action: 'full_sync', entities: 'coffee_station'}).data.stations[0].comment, comment);
  assert.equal(app.call('POST', {action: 'complete_service', entity: 'coffee_station', data: {
    id: station.id, lastServiceDate: '2026-12-26T12:00:00Z', salesAfterService: 0,
    salesUpdatedAt: '2026-12-26T12:00:00Z'
  }}).success, true);
  assert.equal(app.sheets.coffee_station.object().comment, comment);
  assert.equal(put({id: station.id, comment: '', updatedAt: '2026-12-26T13:00:00Z'}).success, true);
  assert.equal(app.sheets.coffee_station.object().comment, '');
});
