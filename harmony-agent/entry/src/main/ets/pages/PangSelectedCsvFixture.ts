// Test-only deterministic synthetic text fixture used by an explicitly registered Previewer wrapper.
// No data discovery, model, file, URL, or external application.
export function selectedCsvFixture():string{
  const rows:string[]=['CSV A,CSV B,CSV C,CSV D','"quoted, comma",2,3,4','"a ""double"" quote",5,6,7','"multi\r\nline",8,9,10'];
  for(let i=4;i<=64;i++)rows.push(i===10?'TEN-CSV,20,30,"long-cell-start '+ 'x'.repeat(160)+' long-cell-end"':i===42?'LATE-CSV,84,126,"late-cell-start '+ 'y'.repeat(160)+' late-cell-end"':i===64?'LAST-CSV,84,126,42':'CSV-'+i+','+(i*2)+','+(i*3)+','+i);
  return rows.join('\r\n')+'\r\n';
}
export function selectedTsvFixture():string{
  const rows:string[]=['\tTSV B\tTSV C\t','1\t2\t3\t4'];
  for(let i=2;i<=64;i++)rows.push(i===10?'TEN-TSV\t20\t30\t40':i===64?'LAST-TSV\t72\t108\t':'TSV-'+i+'\t'+(i*2)+'\t'+(i*3)+'\t'+i);
  return rows.join('\n')+'\n';
}
export function selectedCsvFixtureReply():string{return 'Before selected table\r\n```csv\r\n'+selectedCsvFixture()+'```\r\n~~~tsv\n'+selectedTsvFixture()+'~~~\nAfter selected table';}
