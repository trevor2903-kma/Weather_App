package com.example.weather_app;

import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkInfo;
import android.os.BatteryManager;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import com.google.android.gms.location.Priority;

import java.util.concurrent.CountDownLatch;

public class WeatherWorker extends Worker {

    private final Context context;

    public WeatherWorker(@NonNull Context context, @NonNull WorkerParameters workerParams) {
        super(context, workerParams);
        this.context = context;
    }

    @NonNull
    @Override
    public Result doWork() {
        Log.d("WeatherWorker", "Worker BẮT ĐẦU chạy...");
        // 1. Kiểm tra điều kiện Pin và Mạng
        int locationPriority = determinePriority();
        String priorityName = (locationPriority == Priority.PRIORITY_BALANCED_POWER_ACCURACY) ? "BALANCED (Chính xác TB)" : "LOW POWER (Tiết kiệm Pin)";
        Log.d("WeatherWorker", "--> QUYẾT ĐỊNH CHỌN PRIORITY: " + priorityName);

        // CountDownLatch để đợi các tác vụ bất đồng bộ (Location & API) hoàn thành
        final CountDownLatch latch = new CountDownLatch(1);
        final Result[] result = {Result.failure()};

        LocationHelper locationHelper = new LocationHelper(context);
        WeatherService weatherService = new WeatherService();

        // 2. Lấy vị trí với Priority đã chọn
        locationHelper.getCurrentLocationWithPriority(locationPriority, new LocationHelper.LocationCallback() {
            @Override
            public void onLocationFound(double lat, double lon) {
                Log.d("WeatherWorker", "SUCCESS: Đã tìm thấy vị trí và bắt đầu gọi API.");
                // 3. Gọi API
                weatherService.fetchWeatherData(lat, lon, new WeatherService.WeatherCallback() {
                    @Override
                    public void onSuccess(String resultText) {
                        Log.d("WeatherWorker", "API thành công! Đang lưu và update Widget.");
                        // 4. Lưu Storage
                        WeatherStorage.saveWeatherData(context, resultText);

                        // 5. Cập nhật Widget
                        updateWidget();

                        result[0] = Result.success();
                        latch.countDown(); // Xong việc
                    }

                    @Override
                    public void onError(String error) {
                        Log.e("WeatherWorker", "ERROR: Lỗi khi lấy dữ liệu. " + error);
                        result[0] = Result.retry(); // Thử lại sau nếu lỗi mạng
                        latch.countDown();
                    }
                });
            }

            @Override
            public void onError(String error) {
                Log.e("WeatherWorker", "Lỗi LOCATION: " + error);
                result[0] = Result.failure();
                latch.countDown();
            }
        });

        try {
            latch.await(); // Chặn Worker không cho tắt cho đến khi latch đếm về 0
        } catch (InterruptedException e) {
            e.printStackTrace();
        }
        Log.d("WeatherWorker", "Worker KẾT THÚC với trạng thái: " + result[0]);
        return result[0];
    }

    // Logic chọn Priority dựa trên Pin và Wifi
    private int determinePriority() {
        boolean isWifi = isWifiConnected();
        float batteryPct = getBatteryLevel();

        Log.d("WeatherWorker", "--> Phân tích môi trường: Pin = " + batteryPct + "%, Wifi = " + isWifi);

        // Nếu Pin > 25% VÀ có Wifi -> Dùng Balanced (Chính xác ~100m)
        // Ngược lại -> Dùng Low Power (Tiết kiệm pin, sai số ~10km hoặc dùng trạm phát sóng)
        if (batteryPct > 25 && isWifi) {
            return Priority.PRIORITY_BALANCED_POWER_ACCURACY;
        } else {
            return Priority.PRIORITY_LOW_POWER;
        }
    }

    private void updateWidget() {
        Intent intent = new Intent(context, WeatherWidget.class);
        intent.setAction(AppWidgetManager.ACTION_APPWIDGET_UPDATE);
        int[] ids = AppWidgetManager.getInstance(context)
                .getAppWidgetIds(new ComponentName(context, WeatherWidget.class));
        intent.putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids);
        context.sendBroadcast(intent);
    }

//    private boolean isWifiConnected() {
//        ConnectivityManager cm = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
//        NetworkInfo info = cm.getActiveNetworkInfo();
//        return info != null && info.isConnected() && info.getType() == ConnectivityManager.TYPE_WIFI;
//    }

    private boolean isWifiConnected() {
        ConnectivityManager cm = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
        if (cm == null) return false;

        // Lấy mạng đang hoạt động (Active Network)
        Network network = cm.getActiveNetwork();
        if (network == null) return false;

        // Lấy khả năng của mạng (Capabilities) thay vì NetworkInfo cũ
        NetworkCapabilities capabilities = cm.getNetworkCapabilities(network);
        if (capabilities == null) return false;

        // Kiểm tra xem mạng này có phải là Wifi không
        return capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI);
    }

    private float getBatteryLevel() {
        IntentFilter ifilter = new IntentFilter(Intent.ACTION_BATTERY_CHANGED);
        Intent batteryStatus = context.registerReceiver(null, ifilter);
        int level = batteryStatus != null ? batteryStatus.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) : 50;
        int scale = batteryStatus != null ? batteryStatus.getIntExtra(BatteryManager.EXTRA_SCALE, -1) : 100;
        return (level / (float) scale) * 100;
    }
}
