package com.example.mcp;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import oshi.SystemInfo;
import oshi.hardware.*;
import oshi.software.os.*;

import java.util.*;
import java.util.stream.Collectors;

/**
 * 系统监控工具类，使用 OSHI 库实现
 */
public class SystemMonitor {

    private final SystemInfo systemInfo;
    private final HardwareAbstractionLayer hardware;
    private final OperatingSystem os;
    private final Gson gson;

    public SystemMonitor() {
        this.systemInfo = new SystemInfo();
        this.hardware = systemInfo.getHardware();
        this.os = systemInfo.getOperatingSystem();
        this.gson = new GsonBuilder().setPrettyPrinting().create();
    }

    /**
     * 获取系统全面概览，包括 CPU、内存、磁盘和负载信息
     */
    public String getSystemOverview() {
        Map<String, Object> overview = new LinkedHashMap<>();

        // 系统信息
        overview.put("hostname", os.getNetworkParams().getHostName());
        overview.put("os", os.getFamily() + " " + os.getVersionInfo().getVersion());
        overview.put("uptime", formatUptime(os.getSystemUptime()));

        // CPU 信息
        CentralProcessor processor = hardware.getProcessor();
        Map<String, Object> cpuInfo = new LinkedHashMap<>();
        cpuInfo.put("model", processor.getProcessorIdentifier().getName());
        cpuInfo.put("physical_cores", processor.getPhysicalProcessorCount());
        cpuInfo.put("logical_cores", processor.getLogicalProcessorCount());

        double[] loadAverage = processor.getSystemLoadAverage(3);
        Map<String, Double> load = new LinkedHashMap<>();
        load.put("1min", loadAverage[0] >= 0 ? loadAverage[0] : null);
        load.put("5min", loadAverage[1] >= 0 ? loadAverage[1] : null);
        load.put("15min", loadAverage[2] >= 0 ? loadAverage[2] : null);
        cpuInfo.put("load_average", load);

        long[] prevTicks = processor.getSystemCpuLoadTicks();
        try {
            Thread.sleep(1000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        long[] ticks = processor.getSystemCpuLoadTicks();
        double cpuUsage = processor.getSystemCpuLoadBetweenTicks(prevTicks) * 100;
        cpuInfo.put("usage_percent", Math.round(cpuUsage * 100.0) / 100.0);

        overview.put("cpu", cpuInfo);

        // 内存信息
        GlobalMemory memory = hardware.getMemory();
        Map<String, Object> memoryInfo = new LinkedHashMap<>();
        long totalMemory = memory.getTotal();
        long availableMemory = memory.getAvailable();
        long usedMemory = totalMemory - availableMemory;

        memoryInfo.put("total", formatBytes(totalMemory));
        memoryInfo.put("used", formatBytes(usedMemory));
        memoryInfo.put("available", formatBytes(availableMemory));
        memoryInfo.put("usage_percent", Math.round((double) usedMemory / totalMemory * 10000.0) / 100.0);

        long totalSwap = memory.getVirtualMemory().getSwapTotal();
        long usedSwap = memory.getVirtualMemory().getSwapUsed();
        Map<String, Object> swapInfo = new LinkedHashMap<>();
        swapInfo.put("total", formatBytes(totalSwap));
        swapInfo.put("used", formatBytes(usedSwap));
        swapInfo.put("free", formatBytes(totalSwap - usedSwap));
        memoryInfo.put("swap", swapInfo);

        overview.put("memory", memoryInfo);

        // 磁盘信息
        List<Map<String, Object>> diskList = new ArrayList<>();
        List<OSFileStore> fileStores = os.getFileSystem().getFileStores();
        for (OSFileStore fs : fileStores) {
            if (fs.getTotalSpace() > 0) {
                Map<String, Object> diskInfo = new LinkedHashMap<>();
                diskInfo.put("mount_point", fs.getMount());
                diskInfo.put("device", fs.getName());
                diskInfo.put("type", fs.getType());
                diskInfo.put("total", formatBytes(fs.getTotalSpace()));
                diskInfo.put("used", formatBytes(fs.getTotalSpace() - fs.getUsableSpace()));
                diskInfo.put("available", formatBytes(fs.getUsableSpace()));
                diskInfo.put("usage_percent", Math.round((double) (fs.getTotalSpace() - fs.getUsableSpace()) / fs.getTotalSpace() * 10000.0) / 100.0);
                diskList.add(diskInfo);
            }
        }
        overview.put("disks", diskList);

        return gson.toJson(overview);
    }

    /**
     * 列出按 CPU 和内存使用率排序的 Top 进程
     */
    public String listTopProcesses(int limit) {
        List<OSProcess> processes = os.getProcesses(null, null, limit * 2);

        Map<String, Object> result = new LinkedHashMap<>();

        // 按 CPU 使用率排序
        List<Map<String, Object>> topByCpu = processes.stream()
            .sorted((p1, p2) -> Double.compare(p2.getProcessCpuLoadCumulative(), p1.getProcessCpuLoadCumulative()))
            .limit(limit)
            .map(this::processToMap)
            .collect(Collectors.toList());

        // 按内存使用率排序
        List<Map<String, Object>> topByMemory = processes.stream()
            .sorted((p1, p2) -> Long.compare(p2.getResidentSetSize(), p1.getResidentSetSize()))
            .limit(limit)
            .map(this::processToMap)
            .collect(Collectors.toList());

        result.put("top_by_cpu", topByCpu);
        result.put("top_by_memory", topByMemory);
        result.put("total_processes", os.getProcessCount());
        result.put("thread_count", os.getThreadCount());

        return gson.toJson(result);
    }

    /**
     * 检查指定服务的状态
     */
    public String inspectServiceStatus(String serviceName) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("service_name", serviceName);

        // 搜索匹配服务名称的进程
        List<OSProcess> allProcesses = os.getProcesses();
        List<Map<String, Object>> matchingProcesses = allProcesses.stream()
            .filter(p -> p.getName().toLowerCase().contains(serviceName.toLowerCase()) ||
                        p.getCommandLine().toLowerCase().contains(serviceName.toLowerCase()))
            .map(this::processToMap)
            .collect(Collectors.toList());

        if (matchingProcesses.isEmpty()) {
            result.put("status", "not_running");
            result.put("message", "未找到匹配的进程: " + serviceName);
        } else {
            result.put("status", "running");
            result.put("process_count", matchingProcesses.size());
            result.put("processes", matchingProcesses);
        }

        return gson.toJson(result);
    }

    /**
     * 分析磁盘压力和使用模式
     */
    public String analyzeDiskPressure() {
        Map<String, Object> result = new LinkedHashMap<>();

        List<OSFileStore> fileStores = os.getFileSystem().getFileStores();
        List<Map<String, Object>> diskAnalysis = new ArrayList<>();

        for (OSFileStore fs : fileStores) {
            if (fs.getTotalSpace() > 0) {
                Map<String, Object> analysis = new LinkedHashMap<>();
                analysis.put("mount_point", fs.getMount());
                analysis.put("device", fs.getName());
                analysis.put("type", fs.getType());

                long total = fs.getTotalSpace();
                long used = total - fs.getUsableSpace();
                long available = fs.getUsableSpace();
                double usagePercent = (double) used / total * 100;

                analysis.put("total", formatBytes(total));
                analysis.put("used", formatBytes(used));
                analysis.put("available", formatBytes(available));
                analysis.put("usage_percent", Math.round(usagePercent * 100.0) / 100.0);

                // 确定压力级别
                String pressureLevel;
                String recommendation;
                if (usagePercent >= 95) {
                    pressureLevel = "CRITICAL";
                    recommendation = "需要立即处理！磁盘空间即将耗尽。";
                } else if (usagePercent >= 90) {
                    pressureLevel = "HIGH";
                    recommendation = "尽快清理磁盘空间以避免问题。";
                } else if (usagePercent >= 80) {
                    pressureLevel = "MODERATE";
                    recommendation = "监控磁盘使用情况并计划清理。";
                } else if (usagePercent >= 70) {
                    pressureLevel = "LOW";
                    recommendation = "磁盘使用情况健康但值得关注。";
                } else {
                    pressureLevel = "NONE";
                    recommendation = "磁盘使用情况健康。";
                }

                analysis.put("pressure_level", pressureLevel);
                analysis.put("recommendation", recommendation);

                diskAnalysis.add(analysis);
            }
        }

        result.put("disk_analysis", diskAnalysis);

        // 添加 I/O 统计信息（如果可用）
        List<HWDiskStore> diskStores = hardware.getDiskStores();
        List<Map<String, Object>> ioStats = new ArrayList<>();
        for (HWDiskStore disk : diskStores) {
            Map<String, Object> stat = new LinkedHashMap<>();
            stat.put("name", disk.getName());
            stat.put("model", disk.getModel());
            stat.put("size", formatBytes(disk.getSize()));
            stat.put("reads", disk.getReads());
            stat.put("writes", disk.getWrites());
            stat.put("read_bytes", formatBytes(disk.getReadBytes()));
            stat.put("write_bytes", formatBytes(disk.getWriteBytes()));
            ioStats.add(stat);
        }
        result.put("io_statistics", ioStats);

        return gson.toJson(result);
    }

    /**
     * 将进程转换为 Map 对象
     */
    private Map<String, Object> processToMap(OSProcess process) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("pid", process.getProcessID());
        map.put("name", process.getName());
        map.put("user", process.getUser());
        map.put("state", process.getState().name());
        map.put("cpu_percent", Math.round(process.getProcessCpuLoadCumulative() * 10000.0) / 100.0);
        map.put("memory", formatBytes(process.getResidentSetSize()));
        map.put("memory_percent", Math.round(process.getResidentSetSize() * 10000.0 / hardware.getMemory().getTotal()) / 100.0);
        map.put("threads", process.getThreadCount());
        map.put("uptime", formatUptime(System.currentTimeMillis() / 1000 - process.getStartTime() / 1000));
        map.put("command", process.getCommandLine());
        return map;
    }

    /**
     * 将字节数格式化为人类可读的格式
     */
    private String formatBytes(long bytes) {
        if (bytes < 1024) return bytes + " B";
        int exp = (int) (Math.log(bytes) / Math.log(1024));
        String pre = "KMGTPE".charAt(exp - 1) + "iB";
        return String.format("%.2f %s", bytes / Math.pow(1024, exp), pre);
    }

    /**
     * 将运行时间（秒）格式化为人类可读的格式
     */
    private String formatUptime(long seconds) {
        long days = seconds / 86400;
        long hours = (seconds % 86400) / 3600;
        long minutes = (seconds % 3600) / 60;
        long secs = seconds % 60;

        if (days > 0) {
            return String.format("%d 天, %02d:%02d:%02d", days, hours, minutes, secs);
        } else {
            return String.format("%02d:%02d:%02d", hours, minutes, secs);
        }
    }
}
