# ai-billing SDK：三行接入，自动统计 AI 调用成本

## 一句话

在你的业务方法上**加一个注解**，AI 调用的 token 数和成本就会自动出现在 ai-billing 的看板里——
不用改业务逻辑、不用自己写上报代码、计量失败也不会影响你的服务。

## 接入方式

### 1. 方式一：注解（推荐，零侵入）

```java
import com.xxj.aibilling.sdk.AiMetered;

@Service
public class QcService {

    // 就加这一行：方法正常执行，token/成本在后台自动上报
    @AiMetered(feature = "tcm-qc", model = "gpt-4o")
    public QcResult check(MedicalRecord record) {
        // 原有的 LLM 调用逻辑，一行都不用改
        return llmClient.analyze(record);
    }
}
```

**token 从哪来？** 切面按顺序尝试：

1. 返回值里若有 `promptTokens` / `completionTokens` 字段（POJO getter 或 Map key），直接读取；
2. 读不到则按入参与返回值的字符数粗估（1.5 字符 ≈ 1 token）。

若你的返回值字段名不同，可指定：

```java
@AiMetered(feature = "interpret", model = "qwen-max",
           promptTokensField = "inputTokens", completionTokensField = "outputTokens")
```

### 2. 方式二：手动上报（适合批处理/异步任务）

```java
@Autowired
private IUsageService usageService;

UsageReportRequest req = new UsageReportRequest();
req.setRequestId("my-task:" + taskId);   // 幂等键：同一个 id 上报多次只算一次
req.setFeature("batch-qc");
req.setModel("gpt-4o");
req.setDeptId("dept-1001");
req.setUserId("user-2001");
req.setPromptTokens(1200);
req.setCompletionTokens(400);
// cost 不传：服务端按模型单价自动计算
usageService.report(req);
```

### 3. 方式三：HTTP 直接上报（非 Java 项目）

```bash
curl -X POST http://ai-billing:8080/api/usage/report \
  -H 'Content-Type: application/json' \
  -H 'token: <登录token>' \
  -d '{
    "requestId": "py-job-20261211-001",
    "deptId": "dept-1001",
    "userId": "user-2001",
    "feature": "med-qa",
    "model": "gpt-4o",
    "promptTokens": 800,
    "completionTokens": 200
  }'
```

Python / Node / Go 调用方都能用这条路。

## 钱怎么算

调用方**只传 token 数**，金额由服务端按 yml 里的模型单价算：

```yaml
ai:
  billing:
    # 注意：前缀已是 ai.billing，所以单价直接挂在其下（不多了套一层 pricing）
    default-price:
      prompt: 0.0100      # 每 1000 输入 token 的元价
      completion: 0.0300  # 每 1000 输出 token 的元价
    models:
      gpt-4o:
        prompt: 0.0175
        completion: 0.0700
```

- 没配置的模型 → 走 `default` 单价
- `gpt-4o-2024-08-06` 这类带版本后缀的 → 自动归到 `gpt-4o`
- 调用方显式传了 `cost` → 以传的为准（兼容旧接入）

改价只改 yml，不用改代码、不用改数据库。

## 开关与降级

| 配置 | 作用 |
| --- | --- |
| `AI_METERED_ENABLED=false` | 一键关闭所有注解采集（本地调试用） |
| 异步线程池 | 计量走独立的 `aiUsageExecutor`，队列满直接丢弃，**绝不阻塞业务** |
| 异常策略 | 上报失败只记 WARN，异常不外泄，业务返回值不受影响 |

## 幂等

同一 `requestId` 上报两次只会落一行明细、成本只加一次（靠 `ai_usage.uk_usage_request` 唯一索引）。
切面每次拦截生成新的 requestId，所以「同一个方法调用两次」算两次；「同一批任务重试」请自己传稳定的 requestId。

## 看板

前端三个页面：

- **用量上报**：手工上报入口
- **额度管理**：查看/预扣/提交/释放额度
- **用量看板**：统计卡 + 折线（调用量/成本趋势）+ 饼（成本分布）+ 柱状（token 消耗），全部 ECharts，统一使用墨绿/赭石色板（见 `frontend/src/utils/chartTheme.ts`）
