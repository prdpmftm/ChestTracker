## 2.9.4 (beta 3)

### English
- **Remote take could grab the wrong item**: shulker boxes were matched by item type in the same
  pass as exact matches, so a nearby box with the same colour but different contents could win.
  The search is now two-pass: exact component match first, type fallback only when nothing matches.

### 中文
- **远程取物可能取错**：潜影盒的“按类型”匹配和精确匹配在同一轮里，附近同色但内容不同的潜影盒
  会先被命中。现在改成两轮：先找组件完全一致的，找不到才退回按类型匹配。
