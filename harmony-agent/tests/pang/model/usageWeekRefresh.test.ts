import test from 'node:test';
import assert from 'node:assert/strict';
import { localUsageSummary } from '../../../entry/src/main/ets/core/eta/presentation/localUsage';
import { usageChartEntries, usageWeekKey } from '../../../entry/src/main/ets/core/pang/model/usagePresentation';
import { usagePreviewDocument, USAGE_FIXTURE_DATE } from '../../../entry/src/main/ets/core/pang/model/usagePreviewFixture';

test('refresh keeps the selected day only for unchanged daily totals and calendar dates', () => {
  const snapshot = usagePreviewDocument('recorded');
  const summary = localUsageSummary(snapshot, USAGE_FIXTURE_DATE);
  const key = usageWeekKey(summary);
  assert.equal(usageWeekKey(localUsageSummary(usagePreviewDocument('recorded'), USAGE_FIXTURE_DATE)), key);
  assert.equal(usageWeekKey({ ...summary, models: [] }), key);
  assert.equal(usageChartEntries(summary)[6].fraction, 0.5);
  const changedSnapshot = usagePreviewDocument('recorded');
  changedSnapshot.conversations[0].turns[0].usage = { input: 108, output: 12, total: 120 };
  const changed = localUsageSummary(changedSnapshot, USAGE_FIXTURE_DATE);
  assert.deepEqual(changed.today, summary.today);
  assert.equal(usageChartEntries(changed)[6].fraction, 0.25);
  assert.notEqual(usageWeekKey(changed), key);
  const missing = localUsageSummary(snapshot, USAGE_FIXTURE_DATE);
  missing.today.unknownTurns++;
  assert.notEqual(usageWeekKey(missing), key);
  const empty = usagePreviewDocument('empty');
  const tomorrow = new Date(USAGE_FIXTURE_DATE);
  tomorrow.setDate(tomorrow.getDate() + 1);
  assert.notEqual(usageWeekKey(localUsageSummary(empty, tomorrow.getTime())),
    usageWeekKey(localUsageSummary(empty, USAGE_FIXTURE_DATE)));
});
