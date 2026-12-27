package com.example.rodvss;

import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.widget.EditText;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.appcompat.widget.AppCompatButton;
import androidx.appcompat.widget.SwitchCompat;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.SetOptions;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

public class VehicleProfileActivity extends AppCompatActivity {

    public static final String PREFS_NAME = "RODVSS_PREFS";
    public static final String KEY_VEHICLE_NAME = "active_vehicle_name";
    public static final String KEY_CLEARANCE_CM = "active_clearance_cm";
    public static final String KEY_SAFETY_BUFFER_CM = "global_safety_buffer_cm";

    private TextView tvDriverWelcome, tvActiveVehicleSummary;
    private EditText etVehicleName, etGroundClearance;
    private ProgressBar progressBar;
    private AppCompatButton btnSaveProfile, btnLogout, btnProceedDashboard;
    private AppCompatButton btnPresetHatchback, btnPresetSedan, btnPresetCrossover, btnPresetSuv;
    private SwitchCompat switchThemeMode;

    private FirebaseAuth mAuth;
    private FirebaseFirestore db;
    private FirebaseUser currentUser;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        // Apply saved Day/Night mode before inflating views
        SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        boolean isNight = prefs.getBoolean("night_mode_enabled", false);
        AppCompatDelegate.setDefaultNightMode(
                isNight ? AppCompatDelegate.MODE_NIGHT_YES : AppCompatDelegate.MODE_NIGHT_NO
        );

        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_vehicle_profile);

        mAuth = FirebaseAuth.getInstance();
        db = FirebaseFirestore.getInstance();
        currentUser = mAuth.getCurrentUser();

        if (currentUser == null) {
            navigateToAuth();
            return;
        }

        // Bind Views
        tvDriverWelcome = findViewById(R.id.tvDriverWelcome);
        tvActiveVehicleSummary = findViewById(R.id.tvActiveVehicleSummary);
        etVehicleName = findViewById(R.id.etVehicleName);
        etGroundClearance = findViewById(R.id.etGroundClearance);
        progressBar = findViewById(R.id.progressBar);
        btnSaveProfile = findViewById(R.id.btnSaveProfile);
        btnLogout = findViewById(R.id.btnLogout);
        btnProceedDashboard = findViewById(R.id.btnProceedDashboard);
        switchThemeMode = findViewById(R.id.switchThemeMode);

        btnPresetHatchback = findViewById(R.id.btnPresetHatchback);
        btnPresetSedan = findViewById(R.id.btnPresetSedan);
        btnPresetCrossover = findViewById(R.id.btnPresetCrossover);
        btnPresetSuv = findViewById(R.id.btnPresetSuv);

        // Configure Day/Night Switch state
        int nightFlags = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        boolean currentlyNight = (nightFlags == Configuration.UI_MODE_NIGHT_YES);
        switchThemeMode.setChecked(currentlyNight);
        switchThemeMode.setText(currentlyNight ? "Night" : "Day");

        switchThemeMode.setOnCheckedChangeListener((buttonView, isNightMode) -> {
            getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
                    .edit()
                    .putBoolean("night_mode_enabled", isNightMode)
                    .apply();

            AppCompatDelegate.setDefaultNightMode(
                    isNightMode ? AppCompatDelegate.MODE_NIGHT_YES : AppCompatDelegate.MODE_NIGHT_NO
            );
        });

        // Display Driver Info
        String display = (!TextUtils.isEmpty(currentUser.getDisplayName()))
                ? currentUser.getDisplayName()
                : currentUser.getEmail();
        tvDriverWelcome.setText("Driver: " + display);

        // Default Preset Click Listeners (FR-03)
        btnPresetHatchback.setOnClickListener(v -> applyPreset("Hatchback", 14.0));
        btnPresetSedan.setOnClickListener(v -> applyPreset("Sedan", 16.0));
        btnPresetCrossover.setOnClickListener(v -> applyPreset("Crossover", 18.0));
        btnPresetSuv.setOnClickListener(v -> applyPreset("SUV", 21.0));

        // Save Profile to Firestore (FR-02)
        btnSaveProfile.setOnClickListener(v -> saveVehicleProfile());

        // Logout & clear local vehicle cache
        btnLogout.setOnClickListener(v -> {
            getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
                    .edit()
                    .remove(KEY_VEHICLE_NAME)
                    .remove(KEY_CLEARANCE_CM)
                    .apply();
            mAuth.signOut();
            navigateToAuth();
        });

        // Proceed to Live Telemetry Dashboard
        btnProceedDashboard.setOnClickListener(v -> {
            SharedPreferences p = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
            float savedClearance = p.getFloat(KEY_CLEARANCE_CM, -1f);
            if (savedClearance <= 0) {
                Toast.makeText(this, "Please save a vehicle clearance profile first.", Toast.LENGTH_SHORT).show();
                return;
            }
            Intent intent = new Intent(VehicleProfileActivity.this, DashboardActivity.class);
            intent.setFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            startActivity(intent);
            finish();
        });

        // Load locally cached profile immediately, then sync latest from Firestore & Admin configs
        loadCachedProfile();
        fetchProfileFromFirestore();
        syncDynamicPresetsAndConfig();
    }

    private void syncDynamicPresetsAndConfig() {
        // 1. Sync Admin-updated Vehicle Presets from Firestore
        db.collection("vehicle_presets").get()
                .addOnSuccessListener(snapshots -> {
                    for (DocumentSnapshot doc : snapshots.getDocuments()) {
                        String id = doc.getId();
                        String name = doc.getString("name");
                        Double clearance = doc.getDouble("clearanceCm");
                        if (name == null || clearance == null) continue;

                        String label = String.format(Locale.US, "%s (%.1f cm)", name, clearance);
                        double val = clearance;

                        if ("hatchback".equals(id)) {
                            btnPresetHatchback.setText(label);
                            btnPresetHatchback.setOnClickListener(v -> applyPreset(name, val));
                        } else if ("sedan".equals(id)) {
                            btnPresetSedan.setText(label);
                            btnPresetSedan.setOnClickListener(v -> applyPreset(name, val));
                        } else if ("crossover".equals(id)) {
                            btnPresetCrossover.setText(label);
                            btnPresetCrossover.setOnClickListener(v -> applyPreset(name, val));
                        } else if ("suv".equals(id)) {
                            btnPresetSuv.setText(label);
                            btnPresetSuv.setOnClickListener(v -> applyPreset(name, val));
                        }
                    }
                });

        // 2. Sync Global Safety Buffer configured by Admin
        db.collection("system_config").document("global").get()
                .addOnSuccessListener(snapshot -> {
                    if (snapshot.exists() && snapshot.getDouble("safetyBufferCm") != null) {
                        double buffer = snapshot.getDouble("safetyBufferCm");
                        getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
                                .edit()
                                .putFloat(KEY_SAFETY_BUFFER_CM, (float) buffer)
                                .apply();
                    }
                });
    }

    private void applyPreset(String vehicleType, double clearanceCm) {
        etVehicleName.setText(vehicleType);
        etGroundClearance.setText(String.format(Locale.US, "%.1f", clearanceCm));
        etGroundClearance.setError(null);
    }

    private void loadCachedProfile() {
        SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        String cachedName = prefs.getString(KEY_VEHICLE_NAME, null);
        float cachedClearance = prefs.getFloat(KEY_CLEARANCE_CM, -1f);

        if (cachedName != null && cachedClearance > 0) {
            etVehicleName.setText(cachedName);
            etGroundClearance.setText(String.format(Locale.US, "%.1f", cachedClearance));
            tvActiveVehicleSummary.setText(String.format(Locale.US, "%s — %.1f cm Clearance", cachedName, cachedClearance));
        }
    }

    private void fetchProfileFromFirestore() {
        setLoading(true);
        db.collection("users")
                .document(currentUser.getUid())
                .get()
                .addOnSuccessListener(documentSnapshot -> {
                    setLoading(false);
                    if (documentSnapshot.exists() && documentSnapshot.contains("groundClearanceCm")) {
                        String vehicleName = documentSnapshot.getString("vehicleName");
                        Double clearance = documentSnapshot.getDouble("groundClearanceCm");

                        if (vehicleName != null && clearance != null) {
                            etVehicleName.setText(vehicleName);
                            etGroundClearance.setText(String.format(Locale.US, "%.1f", clearance));
                            tvActiveVehicleSummary.setText(
                                    String.format(Locale.US, "%s — %.1f cm Clearance", vehicleName, clearance)
                            );
                            cacheLocally(vehicleName, clearance.floatValue());
                        }
                    }
                })
                .addOnFailureListener(e -> {
                    setLoading(false);
                    Toast.makeText(this, "Offline mode: using local profile cache.", Toast.LENGTH_SHORT).show();
                });
    }

    private void saveVehicleProfile() {
        String vehicleName = etVehicleName.getText().toString().trim();
        String clearanceStr = etGroundClearance.getText().toString().trim();

        if (TextUtils.isEmpty(vehicleName)) {
            etVehicleName.setError("Enter a vehicle name or select a preset");
            etVehicleName.requestFocus();
            return;
        }

        if (TextUtils.isEmpty(clearanceStr)) {
            etGroundClearance.setError("Enter ground clearance in cm");
            etGroundClearance.requestFocus();
            return;
        }

        double clearanceCm;
        try {
            clearanceCm = Double.parseDouble(clearanceStr);
        } catch (NumberFormatException e) {
            etGroundClearance.setError("Invalid number");
            etGroundClearance.requestFocus();
            return;
        }

        if (clearanceCm < 5.0 || clearanceCm > 50.0) {
            etGroundClearance.setError("Enter a realistic clearance between 5 and 50 cm");
            etGroundClearance.requestFocus();
            return;
        }

        setLoading(true);

        Map<String, Object> profileData = new HashMap<>();
        profileData.put("email", currentUser.getEmail());
        profileData.put("vehicleName", vehicleName);
        profileData.put("groundClearanceCm", clearanceCm);
        profileData.put("updatedAt", FieldValue.serverTimestamp());

        db.collection("users")
                .document(currentUser.getUid())
                .set(profileData, SetOptions.merge())
                .addOnSuccessListener(unused -> {
                    setLoading(false);
                    cacheLocally(vehicleName, (float) clearanceCm);
                    tvActiveVehicleSummary.setText(
                            String.format(Locale.US, "%s — %.1f cm Clearance", vehicleName, clearanceCm)
                    );
                    Toast.makeText(this, "Vehicle profile saved to database!", Toast.LENGTH_SHORT).show();
                })
                .addOnFailureListener(e -> {
                    setLoading(false);
                    Toast.makeText(this, "Failed to save: " + e.getMessage(), Toast.LENGTH_LONG).show();
                });
    }

    private void cacheLocally(String vehicleName, float clearanceCm) {
        getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
                .edit()
                .putString(KEY_VEHICLE_NAME, vehicleName)
                .putFloat(KEY_CLEARANCE_CM, clearanceCm)
                .apply();
    }

    private void setLoading(boolean isLoading) {
        progressBar.setVisibility(isLoading ? View.VISIBLE : View.GONE);
        btnSaveProfile.setEnabled(!isLoading);
    }

    private void navigateToAuth() {
        Intent intent = new Intent(VehicleProfileActivity.this, AuthActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }
}