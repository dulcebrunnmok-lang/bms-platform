/**
 * 契约校验脚本（CI 与本地共用）。
 *
 * 1. 校验所有 MQTT JSON Schema 可编译，且每个 Schema 都有合法示例与非法示例：
 *    合法示例必须通过，非法示例必须被拒绝（T01 验收要求）。
 * 2. 校验 contracts/schemas 下所有 JSONB 字段 Schema 可编译。
 * 3. 用 Redocly 校验 contracts/openapi 下所有 OpenAPI 3.1 文件。
 */
import fs from 'node:fs';
import path from 'node:path';
import { spawnSync } from 'node:child_process';
import { createRequire } from 'node:module';
import { fileURLToPath } from 'node:url';

const require = createRequire(import.meta.url);
// ajv 只提供 CommonJS 入口，这里用 require 加载 draft 2020-12 版本
const Ajv2020 = require('ajv/dist/2020');

const here = path.dirname(fileURLToPath(import.meta.url));
const root = path.resolve(here, '..');
const mqttDir = path.join(root, 'mqtt');
const examplesDir = path.join(mqttDir, 'examples');
const jsonbDir = path.join(root, 'schemas');
const openapiDir = path.join(root, 'openapi');

const failures = [];

function readJson(file) {
  return JSON.parse(fs.readFileSync(file, 'utf8'));
}

function check(condition, message) {
  if (!condition) {
    failures.push(message);
  }
}

function newAjv() {
  return new Ajv2020({
    allErrors: true,
    strict: true,
    // if/then 与 anyOf 分支里只声明 required 是常见写法，不视为错误
    strictRequired: false,
    // 允许 type: ["number", "null"] 这类联合类型
    allowUnionTypes: true,
  });
}

// ---- 1. MQTT Schema 与示例 ------------------------------------------------
const mqttSchemaFiles = fs.readdirSync(mqttDir).filter((f) => f.endsWith('.schema.json')).sort();
const envelope = readJson(path.join(mqttDir, 'envelope.schema.json'));

for (const file of mqttSchemaFiles) {
  const name = file.replace(/\.schema\.json$/, '');
  const schema = readJson(path.join(mqttDir, file));
  const ajv = newAjv();
  let validate;
  try {
    if (name !== 'envelope') {
      ajv.addSchema(envelope);
    }
    validate = ajv.compile(schema);
  } catch (error) {
    failures.push(`${file}: Schema 编译失败 -> ${error.message}`);
    continue;
  }

  const validFile = path.join(examplesDir, `${name}.valid.json`);
  const invalidFile = path.join(examplesDir, `${name}.invalid.json`);

  if (!fs.existsSync(validFile)) {
    failures.push(`${file}: 缺少合法示例 examples/${name}.valid.json`);
  } else {
    const ok = validate(readJson(validFile));
    check(ok === true, `${file}: 合法示例被拒绝 -> ${ajv.errorsText(validate.errors)}`);
  }

  if (!fs.existsSync(invalidFile)) {
    failures.push(`${file}: 缺少非法示例 examples/${name}.invalid.json`);
  } else {
    const ok = validate(readJson(invalidFile));
    check(ok === false, `${file}: 非法示例被错误接受`);
  }

  if (fs.existsSync(validFile) && fs.existsSync(invalidFile)) {
    console.log(`PASS  mqtt/${file}`);
  }
}

// ---- 2. JSONB 字段 Schema -------------------------------------------------
const jsonbSchemaFiles = fs.readdirSync(jsonbDir).filter((f) => f.endsWith('.schema.json')).sort();
for (const file of jsonbSchemaFiles) {
  const schema = readJson(path.join(jsonbDir, file));
  try {
    newAjv().compile(schema);
    console.log(`PASS  schemas/${file}`);
  } catch (error) {
    failures.push(`${file}: Schema 编译失败 -> ${error.message}`);
  }
}

// ---- 3. OpenAPI ----------------------------------------------------------
const redoclyPkgPath = require.resolve('@redocly/cli/package.json');
const redoclyPkg = readJson(redoclyPkgPath);
const redoclyBin = path.join(
  path.dirname(redoclyPkgPath),
  typeof redoclyPkg.bin === 'string' ? redoclyPkg.bin : redoclyPkg.bin.redocly,
);
const openapiFiles = fs
  .readdirSync(openapiDir)
  .filter((f) => f.endsWith('.yaml'))
  .sort()
  .map((f) => path.join(openapiDir, f));

const lint = spawnSync(process.execPath, [redoclyBin, 'lint', '--format=stylish', ...openapiFiles], {
  stdio: 'inherit',
});
if (lint.status !== 0) {
  failures.push(`OpenAPI 校验失败（redocly 退出码 ${lint.status}）`);
} else {
  console.log(`PASS  openapi（${openapiFiles.length} 个文件）`);
}

// ---- 结果 ----------------------------------------------------------------
if (failures.length > 0) {
  console.error(`\n契约校验未通过，共 ${failures.length} 个问题：`);
  for (const failure of failures) {
    console.error(`  - ${failure}`);
  }
  process.exit(1);
}
console.log('\n契约校验全部通过。');
