package cn.c1ride.app;

import android.Manifest;
import android.annotation.SuppressLint;
import android.bluetooth.*;
import android.bluetooth.le.*;
import android.content.Context;
import android.content.pm.PackageManager;
import android.location.LocationManager;
import android.os.*;
import cn.c1ride.app.core.*;
import java.util.*;

/** One main-thread owner and one serialized GATT queue per sensor connection. */
@SuppressLint("MissingPermission")
@SuppressWarnings("deprecation")
final class BleController {
    static final UUID BIKE_SERVICE = uuid(0x00ff), BIKE_NOTIFY = uuid(0xff01),
        BIKE_WRITE = uuid(0xff02), HEART_SERVICE = uuid(0x180d), HEART_MEASUREMENT = uuid(0x2a37),
        CCCD = uuid(0x2902);
    static UUID uuid(int shortId) {
        return UUID.fromString(String.format(Locale.ROOT, "%08x-0000-1000-8000-00805f9b34fb", shortId));
    }
    interface Listener {
        void devices(List<Candidate> devices, SensorScan scan);
        void state(boolean heart, String status);
        void bike(BikeProtocol.Reading reading);
        void heart(int bpm);
    }
    static final class Candidate {
        final BluetoothDevice device;
        final String name;
        final int rssi;
        final boolean advertisesHeart, recommended;
        Candidate(BluetoothDevice device, String name, int rssi, boolean advertisesHeart, boolean recommended) {
            this.device = device; this.name = name; this.rssi = rssi;
            this.advertisesHeart=advertisesHeart; this.recommended=recommended;
        }
        @Override public String toString() { return name + "   " + rssi + " dBm"; }
        String label(boolean heart) {
            return !heart ? name : name+"\n"+(advertisesHeart ? "广播含标准心率标识 · 连接后验证"
                : recommended ? "名称匹配 · 心率服务待验证" : "其他 BLE 设备 · 心率服务未确认");
        }
    }
    private final Context context;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Listener listener;
    private final BluetoothAdapter adapter;
    private final LinkedHashMap<String,Candidate> found = new LinkedHashMap<>();
    private BluetoothLeScanner scanner;
    private ScanCallback scanCallback;
    private boolean scanHeart, allHeartDevices;
    private String scanFailure="";
    private final Link bikeLink = new Link(false), heartLink = new Link(true);

    BleController(Context context, Listener listener) {
        this.context = context; this.listener = listener;
        BluetoothManager manager = context.getSystemService(BluetoothManager.class);
        adapter = manager == null ? null : manager.getAdapter();
    }
    static boolean permitted(Context c) {
        if (Build.VERSION.SDK_INT >= 31)
            return c.checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED
                && c.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED;
        return c.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }
    void scan(boolean heart) { scan(heart,false); }
    void scan(boolean heart, boolean allDevices) {
        stopScan();
        scanHeart = heart; allHeartDevices=heart && allDevices; scanFailure=""; found.clear();
        RideLog.event("C1Ble","scan_requested target="+(heart ? "heart" : "bike")+" all="+allHeartDevices);
        if (!permitted(context)) { scanFailed("请允许蓝牙权限后重新扫描。","permission"); return; }
        try {
            if (adapter == null || !adapter.isEnabled()) {
                scanFailed("请先打开手机系统蓝牙，再点重新扫描。","bluetooth_off"); return;
            }
            if (Build.VERSION.SDK_INT < 31) {
                LocationManager lm = context.getSystemService(LocationManager.class);
                if (lm != null && !lm.isProviderEnabled(LocationManager.GPS_PROVIDER)
                        && !lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                    scanFailed("Android 8–11 扫描蓝牙需要打开系统位置开关，再点重新扫描。","location_off"); return;
                }
            }
            scanner = adapter.getBluetoothLeScanner();
            if (scanner == null) { scanFailed("蓝牙扫描暂不可用，请检查系统蓝牙后重试。","scanner_unavailable"); return; }
            scanCallback = new ScanCallback() {
                @Override public void onScanResult(int type, ScanResult result) {
                    handler.post(() -> {
                        if (scanCallback != this) return;
                        try {
                            ScanRecord record = result.getScanRecord();
                            String name = record == null ? null : record.getDeviceName();
                            if (name == null || name.trim().isEmpty()) {
                                try { name = result.getDevice().getName(); } catch (SecurityException ignored) {}
                            }
                            String address=result.getDevice().getAddress();
                            Candidate previous=found.get(address);
                            if (name==null || name.trim().isEmpty())
                                name=previous==null ? "未命名 BLE 设备 "+(found.size()+1) : previous.name;
                            boolean standardHeart = record != null && record.getServiceUuids() != null
                                && record.getServiceUuids().contains(new ParcelUuid(HEART_SERVICE));
                            standardHeart|=previous!=null && previous.advertisesHeart;
                            boolean matches=SensorScan.recommends(scanHeart,name,standardHeart);
                            Candidate candidate = new Candidate(result.getDevice(),name,result.getRssi(),standardHeart,matches);
                            found.put(address,candidate);
                            // RSSI changes do not rebuild the picker or move its focused item.
                            if (previous==null || !previous.name.equals(name)
                                    || previous.advertisesHeart!=standardHeart || previous.recommended!=matches) publishScan();
                        } catch (SecurityException | IllegalStateException error) {
                            RideLog.warning("C1Ble","scan_result_failed",error);
                            scanFailed("无法读取扫描结果，请检查手机蓝牙权限后重新扫描。","result_access");
                        }
                    });
                }
                @Override public void onScanFailed(int code) {
                    handler.post(() -> {
                        if (scanCallback != this) return;
                        RideLog.event("C1Ble","scan_failed code="+code);
                        scanFailed(code==ScanCallback.SCAN_FAILED_SCANNING_TOO_FREQUENTLY
                            ? "扫描过于频繁，请稍等 30 秒后重新扫描。"
                            : "蓝牙扫描失败（"+code+"），请稍后重新扫描。","system_error");
                    });
                }
            };
            ScanCallback current = scanCallback;
            scanner.startScan(null, new ScanSettings.Builder()
                .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), current);
            publishScan();
            handler.postDelayed(() -> { if (scanCallback == current) stopScan(); }, heart ? 20000 : 12000);
        } catch (SecurityException | IllegalStateException error) {
            RideLog.warning("C1Ble","scan_exception",error);
            scanFailed("无法扫描，请检查手机蓝牙权限和蓝牙开关后重试。","exception");
        }
    }
    private void scanFailed(String message, String reason) {
        scanFailure=message;
        RideLog.event("C1Ble","scan_rejected target="+(scanHeart ? "heart" : "bike")+" reason="+reason);
        if (scanCallback!=null) stopScan(); else publishScan();
    }
    void showAllHeartDevices(boolean all) {
        if (!scanHeart) return;
        allHeartDevices=all;
        RideLog.event("C1Ble","scan_visibility all="+all);
        publishScan();
    }
    private int recommendedCount() {
        int count=0; for (Candidate c:found.values()) if (c.recommended) count++; return count;
    }
    private void publishScan() {
        List<Candidate> visible=new ArrayList<>();
        for (Candidate c:found.values()) if (c.recommended || allHeartDevices) visible.add(c);
        listener.devices(visible,new SensorScan(scanHeart,scanCallback!=null,allHeartDevices,
            found.size(),recommendedCount(),scanFailure));
    }
    void stopScan() {
        if (scanCallback == null) return;
        RideLog.event("C1Ble","scan_stopped target="+(scanHeart ? "heart" : "bike")+" seen="+found.size()
            +" matches="+recommendedCount()+" all="+allHeartDevices);
        ScanCallback old = scanCallback; scanCallback = null;
        try { if (scanner != null) scanner.stopScan(old); }
        catch (SecurityException | IllegalStateException ignored) {}
        publishScan();
    }
    void connect(Candidate candidate, boolean heart) {
        stopScan(); (heart ? heartLink : bikeLink).start(candidate.device);
    }
    boolean connectRemembered(String address) {
        if (!permitted(context)) { listener.state(false,"请允许蓝牙权限"); return false; }
        try {
            if (adapter==null || !adapter.isEnabled()) {
                listener.state(false,"请先打开系统蓝牙"); return false;
            }
            if (!BluetoothAdapter.checkBluetoothAddress(address)) return false;
            stopScan(); bikeLink.start(adapter.getRemoteDevice(address)); return true;
        } catch (SecurityException | IllegalArgumentException | IllegalStateException error) {
            listener.state(false,"无法连接，请检查蓝牙权限和开关"); return false;
        }
    }
    void disconnect(boolean heart) { (heart ? heartLink : bikeLink).stop(); }
    void close() { stopScan(); bikeLink.stop(); heartLink.stop(); }

    private final class Link {
        final boolean heart;
        final ArrayDeque<byte[]> writes = new ArrayDeque<>();
        BluetoothDevice device;
        BluetoothGatt gatt;
        BluetoothGattCharacteristic tx;
        boolean wanted, ready, writing;
        int generation, retries;
        long writeToken;
        String lastStatus;
        Link(boolean heart) { this.heart = heart; }
        void status(String text) {
            if (!text.equals(lastStatus)) {
                lastStatus=text;
                RideLog.event("C1Ble","link_state target="+(heart ? "heart" : "bike")+" state="+text);
            }
            listener.state(heart, text);
        }
        void start(BluetoothDevice selected) {
            stop(); device = selected; wanted = true; retries = 0; open();
        }
        void clearGatt() {
            generation++; writeToken++; ready = false; writing = false; tx = null; writes.clear();
            BluetoothGatt old = gatt; gatt = null;
            if (old != null) {
                try { old.disconnect(); } catch (SecurityException ignored) {}
                old.close();
            }
        }
        void stop() { wanted = false; clearGatt(); status("未连接"); }
        void fail(String message, boolean retry) {
            clearGatt();
            if (!retry) wanted = false;
            status(message + (wanted ? "，正在重连" : ""));
            if (wanted) {
                int token = generation;
                long delay = Math.min(30000L, 1500L << Math.min(retries++,4));
                RideLog.event("C1Ble","retry_scheduled target="+(heart ? "heart" : "bike")+" delayMs="+delay);
                handler.postDelayed(() -> {
                    if (wanted && token == generation) open();
                }, delay);
            }
        }
        void open() {
            if (!wanted || !permitted(context)) { stop(); return; }
            try {
                if (adapter == null || !adapter.isEnabled()) { fail("请打开系统蓝牙", false); return; }
                status("正在连接");
                gatt = device.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE);
                BluetoothGatt attempt = gatt;
                handler.postDelayed(() -> {
                    if (gatt == attempt && !ready) fail("连接超时", true);
                }, 20000);
            } catch (SecurityException | IllegalArgumentException error) {
                fail("连接失败，请检查蓝牙权限", false);
            }
        }
        private final BluetoothGattCallback callback = new BluetoothGattCallback() {
            @Override public void onConnectionStateChange(BluetoothGatt g, int status, int state) {
                handler.post(() -> {
                    if (g != gatt) return;
                    RideLog.event("C1Ble","gatt_state target="+(heart ? "heart" : "bike")+" status="+status+" state="+state);
                    if (status == BluetoothGatt.GATT_SUCCESS && state == BluetoothProfile.STATE_CONNECTED) {
                        try {
                            if (!g.discoverServices()) fail("无法读取服务", true);
                        } catch (SecurityException error) { fail("蓝牙权限已撤销", false); }
                    } else if (state == BluetoothProfile.STATE_DISCONNECTED || status != BluetoothGatt.GATT_SUCCESS)
                        fail("连接已断开", true);
                });
            }
            @Override public void onServicesDiscovered(BluetoothGatt g, int status) {
                handler.post(() -> {
                    if (g != gatt) return;
                    if (status != BluetoothGatt.GATT_SUCCESS) { fail("读取服务失败", true); return; }
                    BluetoothGattService service = g.getService(heart ? HEART_SERVICE : BIKE_SERVICE);
                    if (service == null) {
                        fail(heart ? "未提供标准心率服务，请先确认手表的心率广播功能"
                            : "未找到 C1 Lite 服务", false); return;
                    }
                    BluetoothGattCharacteristic rx = service.getCharacteristic(heart ? HEART_MEASUREMENT : BIKE_NOTIFY);
                    tx = heart ? null : service.getCharacteristic(BIKE_WRITE);
                    if (!heart && tx == null) tx = service.getCharacteristic(BIKE_NOTIFY);
                    if (rx == null || (!heart && tx == null)) { fail("蓝牙数据通道不完整", false); return; }
                    BluetoothGattDescriptor cccd = rx.getDescriptor(CCCD);
                    if (cccd == null) { fail("设备未提供通知订阅通道", false); return; }
                    try {
                        if (!g.setCharacteristicNotification(rx, true)) { fail("无法订阅传感器", true); return; }
                        byte[] value = (rx.getProperties() & BluetoothGattCharacteristic.PROPERTY_NOTIFY) != 0
                            ? BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                            : BluetoothGattDescriptor.ENABLE_INDICATION_VALUE;
                        boolean started;
                        if (Build.VERSION.SDK_INT >= 33)
                            started = g.writeDescriptor(cccd,value) == BluetoothStatusCodes.SUCCESS;
                        else { cccd.setValue(value); started = g.writeDescriptor(cccd); }
                        if (!started) fail("订阅失败", true);
                    } catch (SecurityException error) { fail("蓝牙权限已撤销", false); }
                });
            }
            @Override public void onDescriptorWrite(BluetoothGatt g, BluetoothGattDescriptor d, int status) {
                handler.post(() -> {
                    if (g != gatt) return;
                    if (status != BluetoothGatt.GATT_SUCCESS) { fail("订阅失败", true); return; }
                    ready = true; retries = 0;
                    status(heart ? "已连接，等待心率" : "已连接，正在初始化");
                    if (!heart) {
                        for (String hex : BikeProtocol.INITIALIZATION) writes.add(BikeProtocol.hex(hex));
                        pump();
                        int token = generation;
                        handler.postDelayed(new Runnable() {
                            @Override public void run() {
                                if (token != generation || !ready || g != gatt) return;
                                if (!writing && writes.isEmpty()) { writes.add(BikeProtocol.POLL.clone()); pump(); }
                                handler.postDelayed(this,1000);
                            }
                        },3500);
                    }
                });
            }
            @Override public void onCharacteristicWrite(BluetoothGatt g, BluetoothGattCharacteristic c, int status) {
                handler.post(() -> {
                    if (g != gatt || !writing) return;
                    if (status != BluetoothGatt.GATT_SUCCESS) { fail("写入失败", true); return; }
                    completeWrite(writeToken);
                });
            }
            @Override public void onCharacteristicChanged(BluetoothGatt g, BluetoothGattCharacteristic c, byte[] value) {
                receive(g,value.clone());
            }
            @Override public void onCharacteristicChanged(BluetoothGatt g, BluetoothGattCharacteristic c) {
                byte[] value = c.getValue();
                if (value != null) receive(g,value.clone());
            }
        };
        void receive(BluetoothGatt source, byte[] packet) {
            handler.post(() -> {
                if (gatt != source || !wanted) return;
                if (heart) { listener.heart(HeartRateProtocol.decode(packet)); }
                else {
                    BikeProtocol.Reading r = BikeProtocol.decode(packet);
                    if (r != null) {
                        status("已连接");
                        listener.bike(r);
                    }
                }
            });
        }
        void completeWrite(long token) {
            if (!writing || token != writeToken) return;
            writeToken++; // Invalidate the timeout before pacing the next operation.
            handler.postDelayed(() -> {
                if (!writing || token + 1 != writeToken) return;
                writing = false; pump();
            },200);
        }
        void pump() {
            if (writing || !ready || gatt == null || tx == null || writes.isEmpty()) return;
            byte[] bytes = writes.removeFirst();
            writing = true;
            long token = ++writeToken;
            boolean acknowledged = (tx.getProperties() & BluetoothGattCharacteristic.PROPERTY_WRITE) != 0;
            int type = acknowledged ? BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                : BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE;
            try {
                boolean started;
                if (Build.VERSION.SDK_INT >= 33)
                    started = gatt.writeCharacteristic(tx,bytes,type) == BluetoothStatusCodes.SUCCESS;
                else { tx.setWriteType(type); tx.setValue(bytes); started = gatt.writeCharacteristic(tx); }
                if (!started) { fail("设备忙，写入未开始", true); return; }
                handler.postDelayed(() -> {
                    if (writing && token == writeToken) {
                        if (acknowledged) fail("写入超时",true);
                        else completeWrite(token);
                    }
                },acknowledged ? 3000 : 400);
            } catch (SecurityException error) { fail("蓝牙权限已撤销", false); }
        }
    }
}
