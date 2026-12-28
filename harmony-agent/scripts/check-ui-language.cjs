// Scan ArkUI strings with the TypeScript lexer. Comments and non-display
// switch labels (including Android's historical wire names) are not UI copy.
const fs = require('node:fs');
const path = require('node:path');
const ts = require('typescript');
const base = path.resolve(__dirname, '../entry/src/main/ets/ui');

function messages(source) {
  const scan = ts.createScanner(ts.ScriptTarget.Latest, true, ts.LanguageVariant.Standard, source);
  const messages = [];
  let prior, token;
  while ((token = scan.scan()) !== ts.SyntaxKind.EndOfFileToken) {
    const string = token === ts.SyntaxKind.StringLiteral ||
      (token >= ts.SyntaxKind.FirstTemplateToken && token <= ts.SyntaxKind.LastTemplateToken);
    if (string && prior !== ts.SyntaxKind.CaseKeyword && /\p{Script=Han}/u.test(scan.getTokenValue())) {
      messages.push({line: source.slice(0, scan.getTokenPos()).split('\n').length, text: scan.getTokenText()});
    }
    prior = token;
  }
  return messages;
}

function inspect(folder) {
  for (const item of fs.readdirSync(folder, {withFileTypes:true})) {
    const file = path.join(folder,item.name);
    if (item.isDirectory()) inspect(file);
    else if (/\.e?ts$/.test(file)) {
      for (const message of messages(fs.readFileSync(file,'utf8'))) {
        console.error(path.relative(base,file) + ':' + message.line + ' ' + message.text.slice(0,100));
        process.exitCode = 1;
      }
    }
  }
}
if (require.main === module) inspect(base);
module.exports = {messages};
