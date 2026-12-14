# Renderer 行为契约

> 契约版本 `1.0.0` · 对应 IDL [`Renderer.kt`](Renderer.kt) · 数据来源：[`layout-result.schema.json`](../schema/layout-result.schema.json)

## 1. 职责边界

| 做 | 不做 |
|---|---|
| 按 `SystemLayout` 的 glyph/event_x 画五线谱、六线谱、指法、光标 | 不排版、不算 x、不求解指法、不猜音高 |
| 把逻辑坐标经 `Transform` 映射到设备 | 不自行改缩放/平移 |
| 每帧回传 `currentTransform()` 给批注覆盖层 | 不把覆盖层事件塞进渲染容器 |

## 2. 方法契约

### `draw(sys, xform)`

| 项 | 规定 |
|---|---|
| 前置 | `sys` 来自 `LayoutEngine.build`；`xform` 由视口层给出 |
| 后置 | 只读 `sys`；五线/六线共用 `sys.event_x`；指法标记只消费 glyph 坐标 |
| 线程 | 渲染线程/主线程；draw 内不得做布局、求解、模型推理 |
| 幂等 | 同输入同帧 → 同像素（字体缓存允许） |
| 性能 | 单行 ≤4 ms；不分配大对象 |
| 异常 | 不得吞异常；由平台层统一上报 |
| 平台 | 唯一允许平台绘图 API 的接口；`core/` 只保留声明 |

### `currentTransform()`

| 项 | 规定 |
|---|---|
| 返回 | 最近一次 draw 的逻辑→设备变换；没画过返回单位变换 |
| 用途 | 手写笔批注层用同一逻辑坐标（`event_x + y_baseline`），偏差 ≤1 逻辑像素 |
| 线程 | 渲染线程 |
| 禁止 | 覆盖层自行按屏幕坐标反推变换 |

## 3. 隐性条款 H5：只画不算坐标

**文字**：`draw(sys, xform)` 只画，不算坐标。eventX 的唯一来源是排版结果（F-04）。

**为什么签名里看不出来**：`Renderer` 拿得到 `sys.event_x`，也拿得到音符时值/序号；实现完全可以“为了让符头好看一点”按时间比例再算一次 x。这种微调在单谱表上看不出来，双谱表一叠加就漂移。

**怎么验**：

1. 用假画布记录每次绘制的 x，与 `sys.event_x` 逐项比对，必须完全相等。
2. 传入一组“事件时值/序号被故意打乱但 `event_x` 不变”的 system：绘制 x 仍等于 `event_x`，证明没有按时间/序号反推。
3. 五线谱路径与六线谱路径分别记录 x，断言差 <0.5 px。
4. 静态检查：渲染模块不得 import 布局/时间轴，只依赖 `SystemLayout` 纯数据。

## 4. 批注坐标同步

- 覆盖层与渲染层使用同一逻辑坐标：`event_x` + `y_baseline`。
- 变换参数每帧由 `currentTransform()` 回传，覆盖层不得自行推算。
- 缩放/滚动/翻页/切模式四种事件双向通知。
- 锚点偏差 ≤1 逻辑像素。
- 批注存“元素标识 + 相对偏移”，不存屏幕绝对坐标（A4 硬约束）。

## 5. 符合性测试

见 [`../test/RendererConformanceTest.kt`](../test/RendererConformanceTest.kt)。至少覆盖：不重算 x、五线六线共用、Transform 回传、只读、无平台调用。
