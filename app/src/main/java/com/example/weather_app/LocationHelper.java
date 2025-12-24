package com.example.weather_app;

import android.annotation.SuppressLint;
import android.content.Context;
import android.location.Location;
import android.util.Log;

import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationServices;
import com.google.android.gms.tasks.CancellationTokenSource;
import com.google.android.gms.tasks.OnSuccessListener;

public class LocationHelper {

    private FusedLocationProviderClient fusedLocationClient;

    // Interface callback để trả vị trí về cho MainActivity
    public interface LocationCallback {
        void onLocationFound(double lat, double lon);

        void onError(String error);
    }

    public LocationHelper(Context context) {
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(context);
    }

    @SuppressLint("MissingPermission")
    // Quyền đã được check bên MainActivity nên ta suppress warning ở đây
    public void getLastKnownLocation(LocationCallback callback) {
        fusedLocationClient.getLastLocation()
                .addOnSuccessListener(new OnSuccessListener<Location>() {
                    @Override
                    public void onSuccess(Location location) {
                        if (location != null) {
                            // Tìm thấy vị trí -> trả về toạ độ
                            Log.d("LocationHelper", "Lấy thành công vị trí Cache!");
                            callback.onLocationFound(location.getLatitude(), location.getLongitude());
                        } else {
                            // Không tìm thấy (cache rỗng)
                            Log.e("LocationHelper", "Thua! Cả Live và Cache đều null.");
                            callback.onError("Không tìm thấy vị trí (Cache rỗng). Hãy mở Google Maps để cập nhật vị trí rồi thử lại.");
                        }
                    }
                })
                .addOnFailureListener(e -> {
                    callback.onError("Lỗi khi lấy vị trí: " + e.getMessage());
                });
    }

    // [MỚI] Hàm dùng cho Worker: Cho phép chọn Priority (High/Balanced/Low)
    @SuppressLint("MissingPermission")
    public void getCurrentLocationWithPriority(int priority, LocationCallback callback) {
        Log.d("LocationHelper", "Đang thử lấy vị trí hiện tại (Live)...");

        // Cách 1: Thử lấy vị trí tươi (Live)
        fusedLocationClient.getCurrentLocation(priority, new CancellationTokenSource().getToken())
                .addOnSuccessListener(location -> {
                    if (location != null) {
                        Log.d("LocationHelper", "Lấy thành công vị trí Live!");
                        callback.onLocationFound(location.getLatitude(), location.getLongitude());
                    } else {
                        // NẾU CÁCH 1 THẤT BẠI -> THỬ CÁCH 2 (Lấy Cache)
                        Log.w("LocationHelper", "Vị trí Live trả về null -> Chuyển sang lấy Cache (LastKnown)...");
                        getLastKnownLocation(callback);
                    }
                })
                .addOnFailureListener(e -> {
                    Log.e("LocationHelper", "Lỗi khi lấy Live: " + e.getMessage() + " -> Thử lấy Cache...");
                    getLastKnownLocation(callback);
                });
    }
}
