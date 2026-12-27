import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';

// Fixed Android AppearanceSettingsScreen.kt @ bc970716 puts the theme
// selector in Interface & Effects, after the preceding interface settings.
test('theme mode is the final implemented Interface & Effects row, without an unsupported color palette group',()=>{
  const source=readFileSync(new URL('../../../entry/src/main/ets/ui/eta/screens/AppearanceSettingsScreen.ets',import.meta.url),'utf8');
  const start=source.indexOf('@Builder private interfaceGroup(){');
  const end=source.indexOf('@Builder private content(){');
  assert.ok(start>=0&&end>start);
  const group=source.slice(start,end);
  assert.ok(group.indexOf("controlId:'pang-interface-scale-open'")>=0);
  assert.ok(group.indexOf('this.themeModeRow()')>group.indexOf("controlId:'pang-interface-scale-open'"));
  assert.match(group,/EtaPreferenceDivider\(\{hasLeading:false\}\)\s*this\.themeModeRow\(\)/);
  assert.match(source,/EtaPreferenceGroupTitle\(\{title:\$r\('app.string.appearance_group_interface'\)\}\);EtaPreferenceGroup\(\{content:\(\) => \{ this.interfaceGroup\(\); \}\}\)/);
  assert.doesNotMatch(source,/app.string.appearance_group_color/);
  assert.match(source,/controlId:'pang-appearance-theme'.*onSelectedIndexChange:.*updateAppearance\(\{themeMode:/);
});
