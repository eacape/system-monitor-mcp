package com.example.mcp;

import com.google.gson.*;
import io.javalin.Javalin;
import io.javalin.http.Context;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.*;

/**
 * 跨平台系统监控 MCP 服务器
 * 实现基于 HTTP 的 JSON-RPC 2.0 协议
 * 支持 Linux、Windows、macOS 等操作系统
 */
public class SystemMonitorMcpServer {

    private static final Logger log = LoggerFactory.getLogger(SystemMonitorMcpServer.class);
    private static final Gson gson = new GsonBuilder().setPrettyPrinting().create();
    private static final SystemMonitor systemMonitor = new SystemMonitor();
    private static final String SERVER_NAME = "system-monitor-mcp";
    private static final String SERVER_VERSION = "1.0.0";
    private static final int DEFAULT_PORT = 8080;

    public static void main(String[] args) {
        // 从命令行参数或环境变量获取端口号
        int port = getPort(args);

        log.info("正在启动跨平台系统监控 MCP 服务器...");
        log.info("服务器端口: {}", port);

        // 创建 Javalin HTTP 服务器
        Javalin app = Javalin.create(config -> {
            config.showJavalinBanner = false;
            config.http.defaultContentType = "application/json";
        }).start(port);

        // 健康检查端点
        app.get("/health", ctx -> {
            Map<String, Object> health = new HashMap<>();
            health.put("status", "healthy");
            health.put("server", SERVER_NAME);
            health.put("version", SERVER_VERSION);
            ctx.json(health);
        });

        // MCP JSON-RPC 端点
        app.post("/", ctx -> handleMcpRequest(ctx));

        // 工具列表端点（便于调试）
        app.get("/tools", ctx -> {
            List<Map<String, Object>> tools = new ArrayList<>();
            tools.add(createToolInfo("get_system_overview", "获取系统全面概览，包括 CPU、内存、磁盘和负载信息"));
            tools.add(createToolInfo("list_top_processes", "列出按 CPU 和内存使用率排序的 Top 进程"));
            tools.add(createToolInfo("inspect_service_status", "检查指定服务的状态"));
            tools.add(createToolInfo("analyze_disk_pressure", "分析磁盘压力和使用模式"));
            ctx.json(tools);
        });

        log.info("✅ 跨平台系统监控 MCP 服务器启动成功！");
        log.info("🌐 HTTP 端点: http://localhost:{}/", port);
        log.info("💚 健康检查: http://localhost:{}/health", port);
        log.info("🔧 工具列表: http://localhost:{}/tools", port);
        log.info("可用工具: get_system_overview, list_top_processes, inspect_service_status, analyze_disk_pressure");
    }

    /**
     * 处理 MCP JSON-RPC 请求
     */
    private static void handleMcpRequest(Context ctx) {
        try {
            String body = ctx.body();
            log.info("收到请求: {}", body);

            JsonObject request = JsonParser.parseString(body).getAsJsonObject();
            JsonObject response = handleRequest(request);

            ctx.status(200);
            ctx.result(gson.toJson(response));
        } catch (JsonSyntaxException e) {
            log.error("JSON 解析错误", e);
            JsonObject errorResponse = createErrorResponse(null, -32700, "解析错误", e.getMessage());
            ctx.status(400);
            ctx.result(gson.toJson(errorResponse));
        } catch (Exception e) {
            log.error("处理请求时出错", e);
            JsonObject errorResponse = createErrorResponse(null, -32603, "内部错误", e.getMessage());
            ctx.status(500);
            ctx.result(gson.toJson(errorResponse));
        }
    }

    /**
     * 处理 JSON-RPC 请求
     */
    private static JsonObject handleRequest(JsonObject request) {
        String method = request.has("method") ? request.get("method").getAsString() : null;
        JsonElement id = request.has("id") ? request.get("id") : null;
        JsonElement params = request.has("params") ? request.get("params") : new JsonObject();

        log.info("处理方法: {}, ID: {}", method, id);

        if (method == null) {
            return createErrorResponse(id, -32600, "无效请求", "缺少方法名");
        }

        try {
            switch (method) {
                case "initialize":
                    return handleInitialize(id, params);
                case "tools/list":
                    return handleToolsList(id);
                case "tools/call":
                    return handleToolsCall(id, params);
                case "notifications/initialized":
                    // 客户端通知 - 不需要响应
                    return createSuccessResponse(id, new JsonObject());
                default:
                    return createErrorResponse(id, -32601, "方法未找到", "未知方法: " + method);
            }
        } catch (Exception e) {
            log.error("执行方法时出错: " + method, e);
            return createErrorResponse(id, -32603, "内部错误", e.getMessage());
        }
    }

    /**
     * 处理初始化请求
     */
    private static JsonObject handleInitialize(JsonElement id, JsonElement params) {
        JsonObject result = new JsonObject();
        result.addProperty("protocolVersion", "2024-11-05");

        JsonObject serverInfo = new JsonObject();
        serverInfo.addProperty("name", SERVER_NAME);
        serverInfo.addProperty("version", SERVER_VERSION);
        result.add("serverInfo", serverInfo);

        JsonObject capabilities = new JsonObject();
        JsonObject tools = new JsonObject();
        capabilities.add("tools", tools);
        result.add("capabilities", capabilities);

        return createSuccessResponse(id, result);
    }

    /**
     * 处理工具列表请求
     */
    private static JsonObject handleToolsList(JsonElement id) {
        JsonArray tools = new JsonArray();

        // 工具 1: get_system_overview
        JsonObject tool1 = new JsonObject();
        tool1.addProperty("name", "get_system_overview");
        tool1.addProperty("description", "获取系统全面概览，包括 CPU、内存、磁盘和负载信息");
        JsonObject schema1 = new JsonObject();
        schema1.addProperty("type", "object");
        schema1.add("properties", new JsonObject());
        tool1.add("inputSchema", schema1);
        tools.add(tool1);

        // 工具 2: list_top_processes
        JsonObject tool2 = new JsonObject();
        tool2.addProperty("name", "list_top_processes");
        tool2.addProperty("description", "列出按 CPU 和内存使用率排序的 Top 进程");
        JsonObject schema2 = new JsonObject();
        schema2.addProperty("type", "object");
        JsonObject properties2 = new JsonObject();
        JsonObject limitProp = new JsonObject();
        limitProp.addProperty("type", "integer");
        limitProp.addProperty("description", "返回的进程数量（默认: 10）");
        limitProp.addProperty("default", 10);
        properties2.add("limit", limitProp);
        schema2.add("properties", properties2);
        tool2.add("inputSchema", schema2);
        tools.add(tool2);

        // 工具 3: inspect_service_status
        JsonObject tool3 = new JsonObject();
        tool3.addProperty("name", "inspect_service_status");
        tool3.addProperty("description", "检查指定服务的状态");
        JsonObject schema3 = new JsonObject();
        schema3.addProperty("type", "object");
        JsonObject properties3 = new JsonObject();
        JsonObject serviceNameProp = new JsonObject();
        serviceNameProp.addProperty("type", "string");
        serviceNameProp.addProperty("description", "要检查的服务或进程名称");
        properties3.add("service_name", serviceNameProp);
        schema3.add("properties", properties3);
        JsonArray required3 = new JsonArray();
        required3.add("service_name");
        schema3.add("required", required3);
        tool3.add("inputSchema", schema3);
        tools.add(tool3);

        // 工具 4: analyze_disk_pressure
        JsonObject tool4 = new JsonObject();
        tool4.addProperty("name", "analyze_disk_pressure");
        tool4.addProperty("description", "分析磁盘压力和使用模式，提供优化建议");
        JsonObject schema4 = new JsonObject();
        schema4.addProperty("type", "object");
        schema4.add("properties", new JsonObject());
        tool4.add("inputSchema", schema4);
        tools.add(tool4);

        JsonObject result = new JsonObject();
        result.add("tools", tools);

        return createSuccessResponse(id, result);
    }

    /**
     * 处理工具调用请求
     */
    private static JsonObject handleToolsCall(JsonElement id, JsonElement params) {
        if (!params.isJsonObject()) {
            return createErrorResponse(id, -32602, "无效参数", "参数必须是对象");
        }

        JsonObject paramsObj = params.getAsJsonObject();
        String toolName = paramsObj.has("name") ? paramsObj.get("name").getAsString() : null;
        JsonObject arguments = paramsObj.has("arguments") ? paramsObj.getAsJsonObject("arguments") : new JsonObject();

        if (toolName == null) {
            return createErrorResponse(id, -32602, "无效参数", "缺少工具名称");
        }

        log.info("调用工具: {}", toolName);

        try {
            String resultText;
            switch (toolName) {
                case "get_system_overview":
                    resultText = systemMonitor.getSystemOverview();
                    break;
                case "list_top_processes":
                    int limit = arguments.has("limit") ? arguments.get("limit").getAsInt() : 10;
                    if (limit < 1 || limit > 100) limit = 10;
                    resultText = systemMonitor.listTopProcesses(limit);
                    break;
                case "inspect_service_status":
                    if (!arguments.has("service_name")) {
                        return createErrorResponse(id, -32602, "无效参数", "缺少 service_name 参数");
                    }
                    String serviceName = arguments.get("service_name").getAsString();
                    resultText = systemMonitor.inspectServiceStatus(serviceName);
                    break;
                case "analyze_disk_pressure":
                    resultText = systemMonitor.analyzeDiskPressure();
                    break;
                default:
                    return createErrorResponse(id, -32601, "工具未找到", "未知工具: " + toolName);
            }

            JsonArray content = new JsonArray();
            JsonObject textContent = new JsonObject();
            textContent.addProperty("type", "text");
            textContent.addProperty("text", resultText);
            content.add(textContent);

            JsonObject result = new JsonObject();
            result.add("content", content);

            return createSuccessResponse(id, result);
        } catch (Exception e) {
            log.error("执行工具时出错: " + toolName, e);
            return createErrorResponse(id, -32603, "工具执行错误", e.getMessage());
        }
    }

    /**
     * 创建成功响应
     */
    private static JsonObject createSuccessResponse(JsonElement id, JsonObject result) {
        JsonObject response = new JsonObject();
        response.addProperty("jsonrpc", "2.0");
        if (id != null) {
            response.add("id", id);
        }
        response.add("result", result);
        return response;
    }

    /**
     * 创建错误响应
     */
    private static JsonObject createErrorResponse(JsonElement id, int code, String message, String data) {
        JsonObject error = new JsonObject();
        error.addProperty("code", code);
        error.addProperty("message", message);
        if (data != null) {
            error.addProperty("data", data);
        }

        JsonObject response = new JsonObject();
        response.addProperty("jsonrpc", "2.0");
        if (id != null) {
            response.add("id", id);
        }
        response.add("error", error);
        return response;
    }

    /**
     * 创建工具信息
     */
    private static Map<String, Object> createToolInfo(String name, String description) {
        Map<String, Object> tool = new HashMap<>();
        tool.put("name", name);
        tool.put("description", description);
        return tool;
    }

    /**
     * 从命令行参数或环境变量获取端口号
     */
    private static int getPort(String[] args) {
        // 优先使用命令行参数
        if (args.length > 0) {
            try {
                return Integer.parseInt(args[0]);
            } catch (NumberFormatException e) {
                log.warn("无效的端口号参数: {}, 使用默认端口", args[0]);
            }
        }

        // 其次使用环境变量
        String portEnv = System.getenv("MCP_PORT");
        if (portEnv != null) {
            try {
                return Integer.parseInt(portEnv);
            } catch (NumberFormatException e) {
                log.warn("无效的环境变量 MCP_PORT: {}, 使用默认端口", portEnv);
            }
        }

        // 使用默认端口
        return DEFAULT_PORT;
    }
}
