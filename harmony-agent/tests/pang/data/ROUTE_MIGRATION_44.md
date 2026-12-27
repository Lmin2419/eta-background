# 44 号数据页正式接线场景迁移（46c54448）

设置 → 关于 → 数据备份 → 原有备份体检/导入聊天记录。原始步骤和断言逐条保持原顺序；仅增加打开父页、恢复父页与继续返回的步骤；原始参考哈希不变。

| 场景 | 原步骤 | 新步骤 | 迁移前 SHA-256 | 迁移后 SHA-256 |
|---|---:|---:|---|---|
| tests/ui/31-local-import-entry.json | 16 | 20 | 00652a2353b240012389b26648abdb3d5fee130a8d5dfbbf855bdc1a94efce18 | 7057413a602fa33aeedb6f6d61813e3f0e71296327678e1a2b1a2b96d5001bc1 |
| tests/ui/41-pang-backup-inventory-entry.json | 17 | 21 | 085ae0134ce5aeaf47765b903bbccefec7dc79b50dff8f4510fb494d3b709586 | c0f12fb984050348f5052da94da2abc863b61c74066c8524caef975247db0a94 |
| tests/ui/53-pang41-local-settings-entries.json | 57 | 74 | d61554d450739e19c550ce490b5d6393c9a6a7d96f6c884f260e464619ed3531 | 419737a3ff87d6332a26b37450d6ada4e10c6dea37da936c5371d9988459d4f7 |
| tests/pang/data/local-import-flow-preview.json | 83 | 91 | 4a764b484a4fc9d8428c2e08960ba23a01c2c4ea77399ec08cc2c4c807759b3c | b69f06051d0a3721edc8972d0aa2a637d710808a93a3df87088e3b52b8bb1ca4 |

34-pang-local-diagnostics.json 字节、原始及已审核哈希均未改变；在 shell 原有范围之外增加 data。53 号已审核新 root 场景仍保留 base 范围，并增加 data 范围，保证数据线云端实际覆盖新的父页面。
