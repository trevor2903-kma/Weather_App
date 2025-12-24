package com.example.weather_app;

import android.Manifest;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.os.BatteryManager;
import android.os.Bundle;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.lifecycle.Observer;
import androidx.work.Constraints;
import androidx.work.ExistingPeriodicWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.OneTimeWorkRequest;
import androidx.work.PeriodicWorkRequest;
import androidx.work.WorkInfo;
import androidx.work.WorkManager;

import java.util.concurrent.TimeUnit;

public class MainActivity extends AppCompatActivity {

    private static final int LOCATION_PERMISSION_REQUEST_CODE = 1000;

    // View UI
    private TextView tvBatteryProfile;
    private TextView tvNetworkProfile;
    private TextView tvWeatherProfile;
    private Button btnFetch;

    // Biến quản lý Pin và Mạng
    private BroadcastReceiver batteryReceiver;
    private ConnectivityManager.NetworkCallback networkCallback;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        // 1. Ánh xạ View
        tvBatteryProfile = findViewById(R.id.tvBatteryProfile);
        tvNetworkProfile = findViewById(R.id.tvNetworkProfile);
        tvWeatherProfile = findViewById(R.id.tvWeatherProfile);
        btnFetch = findViewById(R.id.btnFetch);

        // 2. Load dữ liệu thời tiết cũ (Cache)
        loadCachedWeatherData();

        runWorkerAndObserve();

        // 3. Setup WorkManager (Giữ nguyên logic cũ của bạn)
        setupPeriodicWork();

        // 5. Sự kiện bấm nút (Manual Update)
        btnFetch.setOnClickListener(v -> {
            if (checkPermission()) {
                runWorkerAndObserve();
            } else {
                requestPermission();
            }
        });
    }

    // 1. App hiện lên -> Bắt đầu nghe
    @Override
    protected void onStart() {
        super.onStart();
        startMonitoringBattery();
        startMonitoringNetwork();
    }

    // 2. App ẩn đi (Home) hoặc Tắt (Swipe) -> Dừng nghe ngay để tiết kiệm pin
    @Override
    protected void onStop() {
        super.onStop();
        stopMonitoringBattery();
        stopMonitoringNetwork();
    }

    private void startMonitoringBattery() {
        // Tránh đăng ký trùng lặp
        if (batteryReceiver == null) {
            batteryReceiver = new BroadcastReceiver() {
                @Override
                public void onReceive(Context context, Intent intent) {

                    int level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
                    int scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1);
                    int batteryPct = (int) ((level / (float) scale) * 100);

                    int health = intent.getIntExtra(BatteryManager.EXTRA_HEALTH, 0);
                    String healthString = "Unknown";
                    if (health == BatteryManager.BATTERY_HEALTH_GOOD) healthString = "Good";
                    else if (health == BatteryManager.BATTERY_HEALTH_OVERHEAT) healthString = "Overheat";

                    String display = "Health: " + healthString + ", Level: " + level + "/" + scale + " (" + batteryPct + "%)";
                    tvBatteryProfile.setText(display);
                }
            };
            registerReceiver(batteryReceiver, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        }
    }

    private void stopMonitoringBattery() {
        if (batteryReceiver != null) {
            unregisterReceiver(batteryReceiver);
            batteryReceiver = null; // Gán null để lần sau onStart đăng ký lại
        }
    }

    private void startMonitoringNetwork() {
        if (networkCallback == null) {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
            // Cập nhật ngay trạng thái hiện tại (One-shot update)
            updateNetworkUI(cm);

            networkCallback = new ConnectivityManager.NetworkCallback() {
                @Override
                public void onAvailable(@NonNull Network network) {
                    runOnUiThread(() -> updateNetworkUI(cm));
                }
                @Override
                public void onLost(@NonNull Network network) {
                    runOnUiThread(() -> tvNetworkProfile.setText("State: DISCONNECTED"));
                }
                @Override
                public void onCapabilitiesChanged(@NonNull Network network, @NonNull NetworkCapabilities networkCapabilities) {
                    runOnUiThread(() -> updateNetworkUI(cm));
                }
            };
            cm.registerNetworkCallback(new NetworkRequest.Builder().build(), networkCallback);
        }
    }

    private void stopMonitoringNetwork() {
        if (networkCallback != null) {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
            cm.unregisterNetworkCallback(networkCallback);
            networkCallback = null;
        }
    }

    private void updateNetworkUI(ConnectivityManager cm) {
        Network network = cm.getActiveNetwork();
        if (network == null) {
            tvNetworkProfile.setText("State: DISCONNECTED");
            return;
        }

        NetworkCapabilities capabilities = cm.getNetworkCapabilities(network);
        if (capabilities != null) {
            String type = "MOBILE";
            if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
                type = "WIFI";
            } else if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) {
                type = "MOBILE DATA";
            }

            String display = "Type: " + type + ", State: CONNECTED";
            tvNetworkProfile.setText(display);
        }
    }

    // --- PHẦN 3: WEATHER LOGIC (Giữ nguyên logic cũ nhưng đổi ID View) ---
    private void loadCachedWeatherData() {
        String data = WeatherStorage.getWeatherData(this);
        if (!data.equals("Chạm để cập nhật...")) {
            tvWeatherProfile.setText(data);
        }
    }

    private void runWorkerAndObserve() {
        if (!isNetworkAvailable()) {
            // 1. Thông báo cho người dùng
            Toast.makeText(this, "Không có mạng. Hiển thị dữ liệu cũ và chờ kết nối...", Toast.LENGTH_LONG).show();

            // 2. Hiển thị ngay dữ liệu Cache (Không để màn hình Loading)
            loadCachedWeatherData();

            // 3. Vẫn tạo yêu cầu Worker NHƯNG thêm Ràng buộc (Constraint)
            // Để WorkManager tự động chạy nó sau này khi có mạng
            Constraints constraints = new Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build();

            OneTimeWorkRequest manualRequest = new OneTimeWorkRequest.Builder(WeatherWorker.class)
                    .addTag("MANUAL_UPDATE_DELAYED")
                    .setConstraints(constraints) // <--- QUAN TRỌNG: Chỉ chạy khi có mạng
                    .build();

            WorkManager.getInstance(this).enqueue(manualRequest);

            // 4. QUAN TRỌNG: Không khóa nút, Không hiện "Updating..."
            // Kết thúc hàm luôn để người dùng có thể thao tác tiếp
            return;
        }

        tvWeatherProfile.setText("Updating...");
        btnFetch.setEnabled(false);

        OneTimeWorkRequest manualRequest = new OneTimeWorkRequest.Builder(WeatherWorker.class)
                .addTag("MANUAL_UPDATE")
                .build();

        WorkManager.getInstance(this).enqueue(manualRequest);

        WorkManager.getInstance(this).getWorkInfoByIdLiveData(manualRequest.getId())
                .observe(this, new Observer<WorkInfo>() {
                    @Override
                    public void onChanged(WorkInfo workInfo) {
                        if (workInfo != null) {
                            if (workInfo.getState() == WorkInfo.State.SUCCEEDED) {
                                loadCachedWeatherData();
                                Toast.makeText(MainActivity.this, "Cập nhật xong!", Toast.LENGTH_SHORT).show();
                                btnFetch.setEnabled(true);
                            } else if (workInfo.getState() == WorkInfo.State.FAILED) {
                                tvWeatherProfile.setText("Failed to update weather.");
                                btnFetch.setEnabled(true);
                            }
                        }
                    }
                });
    }

    // --- Lifecycle Cleanup ---
    @Override
    protected void onDestroy() {
        super.onDestroy();
        // Hủy đăng ký để tránh rò rỉ bộ nhớ
        if (batteryReceiver != null) {
            unregisterReceiver(batteryReceiver);
        }
        if (networkCallback != null) {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
            cm.unregisterNetworkCallback(networkCallback);
        }
    }

    // --- Các hàm tiện ích setup & Permission (Giữ nguyên) ---
    // Hàm kiểm tra mạng nhanh (Synchronous)
    private boolean isNetworkAvailable() {
        ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
        if (cm == null) return false;
        Network network = cm.getActiveNetwork();
        if (network == null) return false;
        NetworkCapabilities capabilities = cm.getNetworkCapabilities(network);
        return capabilities != null &&
                (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                        capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR));
    }
    private void setupPeriodicWork() {
        Constraints constraints = new Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build();
        PeriodicWorkRequest saveRequest = new PeriodicWorkRequest.Builder(WeatherWorker.class, 15, TimeUnit.MINUTES)
                .setConstraints(constraints).build();
        WorkManager.getInstance(this).enqueueUniquePeriodicWork("WeatherUpdateWork", ExistingPeriodicWorkPolicy.KEEP, saveRequest);
    }

    private boolean checkPermission() {
        return ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    private void requestPermission() {
        ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.ACCESS_FINE_LOCATION}, LOCATION_PERMISSION_REQUEST_CODE);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == LOCATION_PERMISSION_REQUEST_CODE && grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            runWorkerAndObserve();
        }
    }
}