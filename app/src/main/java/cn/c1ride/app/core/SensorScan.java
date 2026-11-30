package cn.c1ride.app.core;

import java.util.Locale;

/** Discovery hints describe advertisements, never a verified heart-rate connection. */
public final class SensorScan {
    public final boolean heart, scanning, allDevices;
    public final int discovered, recommended;
    public final String failure;

    public SensorScan(boolean heart, boolean scanning, boolean allDevices,
            int discovered, int recommended, String failure) {
        this.heart=heart; this.scanning=scanning; this.allDevices=heart && allDevices;
        this.discovered=discovered; this.recommended=recommended;
        this.failure=failure==null ? "" : failure;
    }

    public static boolean recommends(boolean heart, String name, boolean advertisesHeart) {
        String upper=name==null ? "" : name.toUpperCase(Locale.ROOT);
        return heart ? advertisesHeart || upper.contains("GTR") || upper.contains("AMAZFIT")
            || upper.contains("ZEPP") || upper.contains("HEART") : upper.startsWith("KEEP_C1_LITE");
    }

    public String message() {
        if (!failure.isEmpty()) return failure;
        String phase=scanning ? "正在扫描" : "扫描结束";
        if (!heart) {
            if (recommended>0) return phase+"，点击自己的 C1 Lite 连接。";
            return scanning ? "正在寻找 C1 Lite，请保持单车通电。"
                : "未找到 C1 Lite。请确认已通电、靠近，并退出 Keep 和 QZ。";
        }
        if (discovered==0) return scanning ? "正在寻找附近 BLE 设备，请靠近手表。"
            : "本次未收到 BLE 广播。请确认手表开机、靠近，并检查对外心率广播是否已开启。";
        if (allDevices) return phase+" · 发现 "+discovered+" 台 BLE 设备。\n"
            +"仅选择自己的手表或心率设备；连接后才会检查是否提供标准心率。";
        if (recommended==0) return phase+" · 发现 "+discovered+" 台 BLE 设备，暂无心率候选。\n"
            +"可勾选“显示全部 BLE 设备”排查名称筛选；仍需开启对外心率广播。";
        return phase+" · 心率候选 "+recommended+" 台。\n点击自己的设备，连接后检查心率服务。";
    }
}
