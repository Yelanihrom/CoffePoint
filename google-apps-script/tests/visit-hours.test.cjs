const {test} = require('node:test');
const assert = require('node:assert/strict');
const {createHarness} = require('./support.cjs');

test('station weekday hours round trip and legacy partial updates preserve overrides', () => {
  const app = createHarness();
  const station = app.sheets.coffee_station.object();
  const overrides = JSON.stringify({'6': {from: '10:00', to: '14:00'}});
  const put = data => app.call('POST', {action: 'upsert', entity: 'coffee_station', data});
  assert.equal(put({id: station.id, updatedAt: '2026-12-26T10:00:00Z', visitTimeOverrides: overrides}).success, true);
  assert.equal(put({id: station.id, updatedAt: '2026-12-26T11:00:00Z', name: 'Updated'}).success, true);
  const result = app.call('GET', {action: 'full_sync', entities: 'coffee_station'});
  assert.equal(result.data.stations[0].visitTimeOverrides, overrides);
});

test('invalid weekday hours are rejected before changing station', () => {
  for (const value of ['bad', '[]', 'null', '{"8":{"from":"10:00","to":"14:00"}}',
    '{"1":{"from":"24:00","to":"14:00"}}', '{"1":{"from":"10:00"}}']) {
    const app = createHarness();
    const station = app.sheets.coffee_station.object();
    const before = JSON.stringify(app.sheets);
    const result = app.call('POST', {action: 'upsert', entity: 'coffee_station',
      data: {id: station.id, updatedAt: '2026-12-26T10:00:00Z', visitTimeOverrides: value}});
    assert.equal(result.success, false, value);
    assert.equal(JSON.stringify(app.sheets), before);
  }
});
