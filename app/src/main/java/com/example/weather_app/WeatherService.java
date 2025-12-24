package com.example.weather_app;

import android.util.Log;

import org.json.JSONObject;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;

public class WeatherService {

    // Interface để gửi kết quả về MainActivity
    public interface WeatherCallback {
        void onSuccess(String resultText);
        void onError(String error);
    }

    public void fetchWeatherData(double lat, double lon, WeatherCallback callback) {
        // Tạo luồng background để tránh chặn UI
        new Thread(() -> {
            Log.d("WeatherService", "BẮT ĐẦU gọi API trong luồng nền.");
            try {
                // 1. Tạo URL động
                String apiUrl = String.format("https://api.open-meteo.com/v1/forecast?latitude=%s&longitude=%s&current_weather=true", lat, lon);
                URL url = new URL(apiUrl);

                // 2. Kết nối
                HttpURLConnection urlConnection = (HttpURLConnection) url.openConnection();
                urlConnection.setRequestMethod("GET");
                urlConnection.setConnectTimeout(8000);
                urlConnection.connect();

                // 3. Đọc dữ liệu
                BufferedReader reader = new BufferedReader(new InputStreamReader(urlConnection.getInputStream()));
                StringBuilder stringBuilder = new StringBuilder();
                String line;
                while ((line = reader.readLine()) != null) {
                    stringBuilder.append(line);
                }
                reader.close();
                String response = stringBuilder.toString();

                // 4. Parse JSON
                JSONObject jsonObject = new JSONObject(response);
                JSONObject currentWeather = jsonObject.getJSONObject("current_weather");

                double temp = currentWeather.getDouble("temperature");
                double windSpeed = currentWeather.getDouble("windspeed");
                String time = currentWeather.getString("time");

                String result =
                                "Nhiệt độ: " + temp + " °C\n" +
                                "Tốc độ gió: " + windSpeed + " km/h";

                // Trả kết quả thành công
                if (callback != null) {
                    callback.onSuccess(result);
                }

            } catch (Exception e) {
                e.printStackTrace();
                // Trả về lỗi
                if (callback != null) {
                    callback.onError(e.getMessage());
                }
            }
        }).start();
    }
}
