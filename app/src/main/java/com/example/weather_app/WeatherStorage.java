package com.example.weather_app;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

public class WeatherStorage {
    private static final String PREF_NAME = "weather_pref";
    private static final String KEY_DATA = "weather_data";

    public static void saveWeatherData(Context context, String data) {
        SharedPreferences prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        prefs.edit().putString(KEY_DATA, data).apply();
        Log.d("WeatherStorage", "Lưu dữ liệu thành công: " + data);
    }

    public static String getWeatherData(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        return prefs.getString(KEY_DATA, "Chạm để cập nhật...");
    }
}
