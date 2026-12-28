const { test } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const root = path.resolve(__dirname, '../..');
const source = path.join(root, 'app/src/main/java/ru/coffeepoint');

function kotlinFiles(dir) {
  return fs.readdirSync(dir, { withFileTypes: true }).flatMap(entry => {
    const file = path.join(dir, entry.name);
    return entry.isDirectory() ? kotlinFiles(file) : entry.name.endsWith('.kt') ? [file] : [];
  });
}

test('station create and settings share weekday visit hours editor', () => {
  for (const name of ['StationCreateScreen', 'StationSettingsScreen']) {
    const text = fs.readFileSync(path.join(source, `feature/station/ui/${name}.kt`), 'utf8');
    assert.match(text, /import ru\.coffeepoint\.feature\.station\.component\.VisitHoursEditor/);
    assert.match(text, /VisitHoursEditor\(/);
    assert.doesNotMatch(text, /private fun (Editor)?VisitHoursSection/);
  }
  assert.ok(fs.readFileSync(path.join(root, 'docs/ui-kit.md'), 'utf8').includes('VisitHoursEditor'));
});

test('refill and supply have independent screens and reuse stock counters', () => {
  for (const relative of ['refill/ui/RefillStockScreen.kt', 'supply/ui/SupplyStockScreen.kt']) {
    const text = fs.readFileSync(path.join(source, 'feature/service', relative), 'utf8');
    assert.match(text, /ServiceStockCounters\(/);
    assert.match(text, /SyncSendingOverlay\(/);
    assert.doesNotMatch(text, /isSupplyServiceFlow/);
  }
  for (const [process, other] of [['refill', 'supply'], ['supply', 'refill']]) {
    for (const file of kotlinFiles(path.join(source, 'feature/service', process))) {
      assert.ok(!fs.readFileSync(file, 'utf8').includes(`import ru.coffeepoint.feature.service.${other}.`),
        `${process} must not depend on ${other}: ${file}`);
    }
  }
  assert.equal(fs.existsSync(path.join(source, 'feature/service/presentation/ServiceStep1ViewModel.kt')), false);
});

test('refill and supply reuse the key reminder without cross-feature dependencies', () => {
  for (const relative of ['refill/ui/RefillChecklistScreen.kt', 'supply/ui/SupplyChecklistScreen.kt']) {
    const text = fs.readFileSync(path.join(source, 'feature/service', relative), 'utf8');
    assert.match(text, /import ru\.coffeepoint\.feature\.service\.component\.ServiceKeyReminderDialog/);
    assert.match(text, /ServiceKeyReminderDialog\(/);
    assert.match(text, /onClick = \{\s*showKeyReminder = true/);
  }
  assert.ok(fs.readFileSync(path.join(root, 'docs/ui-kit.md'), 'utf8').includes('ServiceKeyReminderDialog'));
});

test('screens use the shared dialog kit instead of independent dialog layouts', () => {
  const offenders = kotlinFiles(source).filter(file => {
    if (file === path.join(source, 'shared/component/AppDialogs.kt')) return false;
    return /\b(?:AlertDialog|BasicAlertDialog|DatePickerDialog|TimePickerDialog)\s*\(/.test(fs.readFileSync(file, 'utf8'));
  });
  assert.deepEqual(offenders.map(file => path.relative(root, file)), []);
});

test('modal design rules are documented for future changes', () => {
  const doc = fs.readFileSync(path.join(root, 'docs/ui-kit.md'), 'utf8');
  for (const component of ['AppDialog', 'AppDialogButton', 'AppDialogActions', 'AppDatePickerDialog', 'AppTimePickerDialog']) {
    assert.ok(doc.includes(component), `Missing UI-kit rule: ${component}`);
  }
});

test('settings and analytics reuse the shared submenu row', () => {
  for (const relative of ['feature/settings/ui/SettingsScreen.kt', 'feature/analytics/ui/AnalyticsMenuScreen.kt']) {
    const text = fs.readFileSync(path.join(source, relative), 'utf8');
    assert.match(text, /import ru\.coffeepoint\.shared\.component\.AppMenuItem/);
    assert.match(text, /AppMenuItem\(/);
  }
  assert.ok(fs.readFileSync(path.join(root, 'docs/ui-kit.md'), 'utf8').includes('AppMenuItem'));
});

test('earnings and analytics reuse the shared period selector', () => {
  for (const relative of [
    'feature/earnings/ui/MonthlyEarningsScreen.kt',
    'feature/analytics/ui/SalesAnalyticsScreen.kt',
  ]) {
    const text = fs.readFileSync(path.join(source, relative), 'utf8');
    assert.match(text, /import ru\.coffeepoint\.shared\.component\.AppPeriodSelector/);
    assert.match(text, /\bAppPeriodSelector\s*\(/);
    assert.doesNotMatch(text, /fun\s+(?:PeriodDateCard|PeriodDate)\s*\(/);
  }
  const doc = fs.readFileSync(path.join(root, 'docs/ui-kit.md'), 'utf8');
  for (const component of ['AppPeriodSelector', 'AppPeriodDateField']) {
    assert.ok(doc.includes(component), `Missing UI-kit rule: ${component}`);
  }
  const instructions = fs.readFileSync(path.join(root, 'AGENTS.md'), 'utf8');
  assert.ok(instructions.includes('AppPeriodSelector'));
});

test('foreground data operations reuse the blocking loader', () => {
  for (const relative of [
    'feature/analytics/ui/SalesAnalyticsScreen.kt',
    'feature/analytics/ui/ServiceVisitHistoryScreen.kt',
    'feature/earnings/ui/MonthlyEarningsScreen.kt',
    'feature/settings/ui/NotificationSettingsScreen.kt',
    'feature/supplycatalog/ui/SupplyCatalogScreen.kt',
  ]) {
    const text = fs.readFileSync(path.join(source, relative), 'utf8');
    assert.match(text, /import ru\.coffeepoint\.shared\.component\.SyncSendingOverlay/);
    assert.match(text, /\bSyncSendingOverlay\s*\(/);
    assert.doesNotMatch(text, /\b(?:CircularProgressIndicator|LinearProgressIndicator|BlockingLoaderOverlay)\s*\(/);
  }
});

test('warehouse and service intervals reuse the numeric input', () => {
  for (const relative of ['feature/warehouse/ui/WarehouseStockSettingsScreen.kt',
    'feature/settings/ui/ServiceIntervalSettingsScreen.kt']) {
    const text = fs.readFileSync(path.join(source, relative), 'utf8');
    assert.match(text, /import ru\.coffeepoint\.shared\.component\.AppNumberInput/);
    assert.match(text, /\bAppNumberInput\s*\(/);
    assert.doesNotMatch(text, /\bOutlinedTextField\s*\(/);
  }
  assert.ok(fs.readFileSync(path.join(root, 'docs/ui-kit.md'), 'utf8').includes('AppNumberInput'));
});

test('warehouse and additional write off share the number stepper', () => {
  for (const relative of ['feature/warehouse/ui/WarehouseStockScreen.kt',
    'feature/service/supply/ui/AdditionalWarehouseWriteOffDialog.kt']) {
    const text = fs.readFileSync(path.join(source, relative), 'utf8');
    assert.match(text, /\bAppNumberStepper\s*\(/);
    assert.doesNotMatch(text, /\bOutlinedTextField\s*\(/);
  }
  const stepper = fs.readFileSync(path.join(source, 'shared/component/AppNumberStepper.kt'), 'utf8');
  assert.match(stepper, /AppNumberInput\(/);
  assert.match(stepper, /CounterButton\(/);
});

test('station and dashboard share maintenance intervals and due-date calculation', () => {
  for (const relative of ['feature/station/ui/StationScreen.kt', 'feature/dashboard/model/TechServiceDashboardItem.kt']) {
    const text = fs.readFileSync(path.join(source, relative), 'utf8');
    assert.doesNotMatch(text, /const val \w+SERVICE_INTERVAL_DAYS/);
    assert.match(text, /\bisServiceDue\s*\(/);
  }
  const notification = fs.readFileSync(path.join(source, 'core/notification/StationAttentionNotification.kt'), 'utf8');
  assert.match(notification, /ServiceIntervalRepository\(context\)\.read\(\)/);
  assert.match(notification, /supplyAttentionTechServiceDashboardItems\(role, intervals\)/);
});
