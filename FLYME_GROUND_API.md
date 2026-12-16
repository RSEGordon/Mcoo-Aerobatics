# FlyMe 地面特技接口提案

基线为本地 FlyMe `26.49.100+26.2` 轮式转向分支和公开 API 1.3。下文的 API 1.4 是建议版本，新增类型和方法均为草案。

范围限于持续漂移与特技驾驶。FlyMe 在服务端求解车辆运动，Aerobatics 在客户端处理键鼠、手柄、反打辅助和镜头。服务器只需安装支持地面特技的 FlyMe。

## 原有驾驶行为的兼容约定

- 开放接口和启用特技物理分开实施。仅增加查询、注册提供方或读取遥测时，原有输入映射、按键优先级、普通控制帧和物理行为保持原样。尚未实现的特技能力报告为不可用。
- 地面特技默认关闭，独立于飞行特技和 FlyMe 的轮式转向开关。关闭时 `isActive()` 返回 `false`，沿用 API 1.3 的提供方顺序和原生输入回退。原有提供方调用 `GroundInputSink.set(...)` 始终走原有驾驶逻辑。
- 仅当玩家开启地面特技、当前提供方赢得本次采样且服务端接受该车的特技输入时，才为该实例启用对应的特技物理。其他车辆继续按各自的驾驶设置运行。特技模式不写入 FlyMe 的轮式转向偏好。
- 旧服、能力不匹配或遥测失效时，附属让出控制和镜头。退出时清空特技指令，保留车辆实际速度与姿态，再由原驾驶逻辑接续。

## 两阶段交付范围

| 阶段 | FlyMe 服务端 | FlyMe 公开接口 | Aerobatics |
| --- | --- | --- | --- |
| 一 · 持续漂移 | 前后轴分别计算抓地，保留横向速度和偏航角速度，支持松手刹后靠油门维持漂移 | 能力查询、地面特技输入、同一服务器 tick 的动态数据、第三人称水平偏角 | 键盘渐变、反打与漂移角辅助、漂移镜头、烧胎与定圆操控 |
| 二 · 特技驾驶 | 按载具包区分前驱、后驱、四驱，允许倒车甩头、连续旋转和飞坡姿态控制 | 驱动参数、比例制动、空中俯仰和横滚输入、离地和落地状态 | J-Turn、钟摆切弯、360°、手柄扳机、飞坡和落地辅助 |

第一阶段以一辆后驱测试车打通全流程。第二阶段复用相同输入帧和遥测格式。J-Turn、钟摆、定圆和 360° 都由操控和物理产生。

## 复用 API 1.3

- 通过 `FlyMeApi.registerGroundControlProvider(...)` 注册。沿用 `isActive`、`sample`、`onControlLost`、`priorityKeyMappings` 和同一 tick 的原生驾驶回退。
- `GroundInputSink.set(throttle, steer, brake, handbrake)` 已支持基础轴。`steer` 左正右负，`throttle` 正向驱动、负向制动至停稳再倒车。`triggerHorn()` 和 `setRevving()` 保留原义。
- `currentGroundParams()` 已有轴距、轮距、轮径、限速和弹射参数。`currentGroundStatus()` 已有轮角、漂移角、悬挂、接地和蓄力。`currentVehicleAttitude()` 已有世界速度和姿态。
- `requestCameraOverride(...)` 已能申请镜头控制，`setThirdPersonOffset(...)` 可调整位置。水平偏角仍需扩展。

## 建议新增的最小接口

### 1. 能力与参数

```java
// FlyMeApi，返回本机正在驾驶的实例协商后的能力
static Optional<GroundStuntCapabilities> currentGroundStuntCapabilities();
```

| 字段 | 含义 |
| --- | --- |
| `instanceId` | 与 `GroundControlContext.instanceId()` 匹配后才使用 |
| `dynamicDrift`、`analogBrakes`、`airControl` | 分别表示服务端和当前载具支持的能力，允许逐项降级 |
| `driveType`、`frontDriveShare` | `FWD`、`RWD`、`AWD`，前轴驱动力占比为 0 至 1 |
| `maxSteerDeg`、`maxYawRateDegPerSec` | 物理舵角和偏航速率上限，由载具包或剖面提供 |
| `maxAirPitchRateDegPerSec`、`maxAirRollRateDegPerSec` | 空中控制上限，未启用时为零 |

能力随上车、换车、载具包重载或服务端策略变化刷新。`Optional.empty()` 表示当前不可用。是否实际生效看服务端返回的 `stuntActive`。Aerobatics 的特技开关只请求本次驾驶使用特技物理，退出后恢复 FlyMe 原有轮式转向偏好。

### 2. 地面特技输入

```java
// 在 GroundInputSink 上增加兼容旧实现的默认方法
default boolean setStunt(float throttle, float steer, float brake, float handbrake,
                         float airPitch, float airRoll) {
    return false;
}
```

- `throttle`、`steer` 沿用 1.3 的正负约定。脚刹和手刹独立取 `[0,1]`，单踩脚刹只减速。手柄可用 RT 给油、LT 制动，倒车用单独映射或停稳换向。仅支持数字制动时由 FlyMe 明确映射成按下或松开。
- `airPitch`、`airRoll` 取 `[-1,1]`，正值分别为低头和右滚。仅服务端判定离地且能力允许时有效。落地立即清空空中指令。地面偏航仍由转向和轮胎受力决定。
- `setStunt` 成功即提交一整帧并请求特技模式，返回值表示本地暂存成功。`GroundControlProviderBridge` 应把它计作有效写入，沿用原有仲裁。`sample` 返回 `false` 时丢弃该帧。普通帧或特技帧每 tick 只发送一种，复用实例校验、输入序号和超时处理。
- `setStunt` 失败时，Aerobatics 返回 `false`，由 FlyMe 继续尝试其他提供方或原生输入。收到普通输入、超时、换车或离线时服务端退出特技状态。
- 可选增加 `GroundControlContext.nativeInput()`，返回本 tick 经 FlyMe 改键与冲突处理后的键盘输入。当前提供方成功提交会替换整个原生输入帧，这个快照可以避免附属重复实现 W/空格、S 和双踏板规则。

### 3. 只读动态数据

```java
// FlyMeApi，仅查询本机正在驾驶的地面载具
static Optional<GroundDynamics> currentGroundDynamics();
```

| 字段 | 用途 |
| --- | --- |
| `instanceId`、`serverTick`、`stuntActive` | 同车同帧、样本去重、识别实际模式 |
| `forwardMps`、`lateralMps`、`yawDeg`、`yawRateDegPerSec` | 纵向前进为正，横向沿车身局部 +X 为正，偏航按 Minecraft 的正方向。用于反打和连续旋转 |
| `frontSlipAngleDeg`、`rearSlipAngleDeg` | 前后轴轮胎朝向与接地点速度方向的有符号夹角，区分推头和甩尾 |
| `frontSlipRatio`、`rearSlipRatio` | 有符号纵向滑移率，正值表示驱动空转，负值表示制动滑移，静止时使用有限值 |
| `drifting`、`burnout`、`onGround` | 分别报告实际侧滑、蓄力烧胎和接地。原地绕前轴旋转与高速漂移分开识别 |
| `pitchDeg`、`rollDeg`、`pitchRateDegPerSec`、`rollRateDegPerSec`、`verticalMps` | 第二阶段用于飞坡和落地辅助，抬升为正 |

驾驶辅助读取最新服务端物理样本。同一快照内各值来自同一个 `serverTick`，重复读取相同 tick 不推进控制器积分。既有 `GroundVehicleStatus` 的字段和语义保持兼容。遥测过期、下车或断线时返回空值。

现有 `driftAngleDeg()` 的分母使用纵向速度绝对值，无法区分正向和倒向。`speedKmh()` 只含纵向速度。大角度漂移和 J-Turn 用有符号纵横速度计算方向和水平速率。完整旋转用连续样本间最短航向差累加，换车或样本断档时重置。原地低速时保持车头镜头，避免方向抖动。

### 4. 漂移镜头

```java
// CameraOverrideHandle，仅影响第三人称视角
default boolean setThirdPersonYawOffset(float degrees) {
    return false;
}
```

偏角相对车头，方向与 Minecraft 偏航一致。第三人称前视由 FlyMe 处理镜像。Aerobatics 按车头和速度方向的最短夹角计算目标并平滑过渡。FlyMe 用最终方向做遮挡检测，自由观察优先，退出接管释放偏角。该接口不改变玩家朝向、车辆姿态或持久设置。

## FlyMe 物理验收

1. **松手刹后可控**。在后驱测试车上用手刹起漂，松开后继续给油和反打。横向速度连续变化，前后轴可重新获得抓地。收油后可以恢复直行。直线停车打方向保持车身静止。
2. **动力漂移和定圆**。不拉手刹也能在足够驱动力下突破后轴抓地。定圆时车身沿圆周移动，蓄力烧胎时才以前轴为支点。反打和大幅度转向仍受载具包约束。
3. **换向与驱动形式**。同角度前进和倒车转向相反。倒车甩头跨过 ±180° 时遥测和镜头连续。前驱、后驱、四驱在同一测试场地可观察到不同轴的驱动滑移。
4. **飞坡**。离地后保留惯性，空中姿态输入不产生额外推进。接地后平滑交回地形和悬挂，沿用碰撞与着陆结算。
5. **原有操控回归**。在相同车辆、初始状态、地形和逐 tick 输入下，对比扩展前的 FlyMe、仅开放 API 的 FlyMe、安装附属但关闭地面特技三种情况。轮式转向开、关各测一次，核对前进、制动转倒车、手刹漂移、烧胎弹射和飞坡落地的控制帧及轨迹一致。另测旧服回退、API 1.3 提供方接管、两名驾驶员独立切换，以及退出特技后恢复原有偏好。

## 对接位置

FlyMe 的 `GroundPhysicsSolver.step` 当前使用手刹、速度与方向输入判定漂移，`rolling` 分支清零横向速度。`updateAttitude` 由地形和悬挂更新俯仰与横滚。保留这些普通驾驶规则。持续漂移和飞坡姿态控制在服务端接受特技输入后走单独的求解分支。输入链路经过 `GroundControlProviderBridge`、`VehicleInputSender` 和服务端的 `VehicleRuntime`。新增能力使用可协商的扩展通道，既有控制帧布局保持兼容。

Aerobatics 当前 `build.gradle` 使用 FlyMe `26.37.69+26.2` 的 API 1.1。接入时需要更新 `tools/prepare.py` 与编译依赖。将地面提供方放在可选兼容类里，运行时先探测 API 再加载，旧客户端仍可使用原飞行功能。
