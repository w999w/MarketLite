# 商店原生功能设置契约（维护核验）

已核验本地样本：`com.xiaomi.market` 4.131.s.00 / 40008780，APK SHA-256 `47D7725F38A78C985AA4CEBEB2D925C8622627EE494F0A7F4B1BA99E95CFBD74`。这是静态证据；JVM 测试使用替身，不是实机开关测试。当前不凭同名类、近似版本号或静态标签向其他版本扩张。

## 4.131.10 / 40008800 样本核对

从已授权测试机读取的 APK 为 69,139,707 字节，SHA-256 为 `C40D2F8F3B495CDA1AD164B2038D96E6B71E0AC4A06376F0A8036D2A173706DC`。用 `aapt dump badging` 从清单独立读到 `com.xiaomi.market`、`4.131.10`、`40008800`。对两份样本运行 `aapt dump xmltree <apk> res/bzf.xml`：各有 17 个 CheckBoxPreference，仅将 `@0x…` 形式的资源引用编号归一后，完整输出相同（包括 key、节点层次和默认值）。这不验证资源标题的实际文本、运行时可见性、业务回调或写后效果；也不代表 17 项都应交给模块控制。

40008800 未热修复 DEX 中，福利、活动专题、视频专区、软件快应用及软件全球上网五项与下表业务行为一致。福利的 click 分派不要求确认，change 只记统计，正向持久值与离开页面时更新的反向缓存必须一致。短剧分支仅在原生可见条件满足时启用。其余三个 setter 负责持久化；通知顺序仍是先刷新，再为需要的项发布带 key 的事件。仍由宿主选择默认 SharedPreferences 或 MMKV。模块按精确版本和逐项清单接入，运行时还须通过 XML、热修复检查和真实读取。此处是静态契约核验，不代表实机双向读写已通过。

40008800 果园亦已核对：正向 getter/setter 使用同一键，支持且可见时才绑定，无二次确认、不刷新频道。原生页在 onStop 按进入页面以来的净变化投递 OrchardSwitchChangedData；模块没有这个页面生命周期，每次独立提交且读回变化后立即通知，同值不重复通知。两次独立提交不等价于原生页内往返切换后再离页。

## 显示值与官方模型

`FunctionSettingsFragment.onCreatePreferences` 加载 `R.xml.function_settings`（本样本资源 ID `0x7f170009`，路径 `res/bzf.xml`）。下表各项是 `CheckBoxPreference`，XML 正向默认值均为 `true`。`onPreferenceChange` 委托 `PreferenceHelperKt.onPreferenceKeyChange`；`onPreferenceClick` 委托的 `onPreferenceKeyClick` 不含下列键的确认分支。只重放业务效果，不伪造页面曝光、点击或统计。

| 模块键 / 官方标题 | 原生 XML key | 正向读取 / 写入 | 生效条件和变更通知 |
|---|---|---|---|
| `orchard` 果园入口 | `pref_key_orchard` | `SettingsUtils.isOrchardEnabled` / `setOrchardEnabled` | 同时满足 `OrchardEntranceManager.isOrchardSupported()`、`isSwitchVisible()`；原 `onStop` 在变化时 post 新的 `FunctionSettingsFragment$OrchardSwitchChangedData`。 |
| `welfare` 显示福利活动 | `pref_key_need_welfare` | 正向存储值与 `!SettingsUtils.needBlockWelfare()` 一致才可写；先正向保存，再 `setNeedBlockWelfare(!visible)` 更新纯缓存 | 原生 `onPause` 比较复选框前后状态，更新反向缓存，post 新的 `FunctionSettingsFragment$WelfareSettingsData`。原文：关闭后，将无法使用福利活动相关功能。 |
| `campaign` 活动专题页 | `pref_key_h5_topic` | `isH5TopicEnabled` / `setH5TopicEnabled` | 调用官方 `PreferenceHelperKt.refreshTabs()`；关闭不再展示专题页内容。 |
| `video` 视频专区 | `pref_key_short_play` | 原生 `PrefUtils.getBoolean/setBoolean` | 严格沿用 `PageConfig.get().useShortplayTab()` 可见条件，变更后 `refreshTabs()`。关闭按官方策略替换专区；不是视频自动播放控制。 |
| `software_global` 软件-全球上网 | `pref_key_global_net` | `isGlobalNetEnabled` / `setGlobalNetEnabled` | `refreshTabs()` 后 post `new SettingChangedEvent(原生 key)`；仅此功能入口。 |
| `software_quick` 软件-快应用 | `pref_key_quick_app` | `isQuickAppEnabled` / `setQuickAppEnabled` | 同上，仅此入口，不是系统快应用服务开关。 |

`refreshTabs()` 是已定位的 private static `void()` 方法：按官方视频区状态调用 `PageConfig.get().updateTabs(...)` 并 post 原生模式刷新事件。访问器总是在主线程调用生效路径（不需要 Activity）。构造通知前先解析全部所需签名，重复写同值不再发事件；业务缓存和存储不一致时拒写。Fragment 或监听帮助类的 `public static ChangeQuickRedirect changeQuickRedirect` 非空时，也不复用旧的分支/确认语义。

**默认存储不能直接写文件。** DEX 中 `PrefUtils.getSharedPrefFromParams(empty PrefFile[])` 选 `PrefFile.DEFAULT`，枚举常量绑定 `com.xiaomi.market_preferences`。`getSharedPref(DEFAULT)` 在 `MmkvManager.getUseMMKV()` 时使用 MMKV，否则走 `PreferenceManager.getDefaultSharedPreferences`。原生 Activity（`BaseActivity.getSharedPreferences`）也在相同条件下将默认名转入 `PrefUtils.getMMKV(name)`。因此代码只调用宿主的 `PrefUtils` 和正式业务 setter，不新建另一份配置、不经 root、不绑定硬编码的私有文件路径。

**未映射：**近期小游戏项受隐私回应/实验和不同标题策略约束；小游戏服务不是纯展示；抽奖项的原生说明为“关闭后，将无法使用游戏抽奖功能”，不当作仅隐藏入口。无关安全、权限、锁定、未成年人、安装类开关不加入目录。

## 复查

- `test-access.ps1 -AndroidJar <SDK 35 android.jar>`：编译真实访问器，覆盖正反向、持久值/缓存、可见条件、完整事件、重复写、缺失依赖、失败恢复和主线程排队取消。
- `OfficialFeatureAudit.java`：独立、固定名单、无依赖的静态字节码指纹工具。可用 JDK 8+ 编译，`java -cp <class-dir> OfficialFeatureAudit <经过授权的商店.apk>`。仅输出指定方法签名、访问标志、解析引用后的 SHA-256 和白名单链接标签；不解包到磁盘、不读取偏好、不调用宿主函数。它是维护工具，不随模块打包。
- 指纹移除 Robust 分发序言及其每构建编号；普通指令的类型/字段/方法/字符串索引按实际引用规范化，分支按指令位置规范化。可以比对整体方法或某个 key 分支。不同指纹不是等价证明；只有复查相关语义、事件及所用 XML 后才可新增构建。
