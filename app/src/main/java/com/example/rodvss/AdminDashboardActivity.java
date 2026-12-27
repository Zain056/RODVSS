package com.example.rodvss;

import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.appcompat.widget.AppCompatButton;
import androidx.appcompat.widget.SwitchCompat;

import com.google.android.material.textfield.TextInputEditText;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.SetOptions;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

public class AdminDashboardActivity extends AppCompatActivity {

    private FirebaseAuth mAuth;
    private FirebaseFirestore db;
    private FirebaseUser currentAdmin;

    private TextView tvAdminEmail, tvStatUsersCount, tvStatPresetsCount, tvStatSafetyBuffer;
    private SwitchCompat switchAdminTheme;
    private AppCompatButton btnAdminLogout, btnAddPreset, btnSaveGlobalConfig;
    private TextInputEditText etConfigBuffer, etConfigTireWidth, etConfigAlertRadius;
    private LinearLayout presetsListContainer, usersListContainer;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        SharedPreferences themePrefs = getSharedPreferences(VehicleProfileActivity.PREFS_NAME, MODE_PRIVATE);
        boolean isNight = themePrefs.getBoolean("night_mode_enabled", false);
        AppCompatDelegate.setDefaultNightMode(
                isNight ? AppCompatDelegate.MODE_NIGHT_YES : AppCompatDelegate.MODE_NIGHT_NO
        );

        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_admin_dashboard);

        mAuth = FirebaseAuth.getInstance();
        db = FirebaseFirestore.getInstance();
        currentAdmin = mAuth.getCurrentUser();

        if (currentAdmin == null) {
            navigateToAuth();
            return;
        }

        bindViews();
        setupThemeSwitch();
        setupListeners();

        tvAdminEmail.setText("Admin: " + currentAdmin.getEmail());

        loadVehiclePresets();
        loadGlobalConfig();
        loadRegisteredUsers();
    }

    private void bindViews() {
        tvAdminEmail = findViewById(R.id.tvAdminEmail);
        tvStatUsersCount = findViewById(R.id.tvStatUsersCount);
        tvStatPresetsCount = findViewById(R.id.tvStatPresetsCount);
        tvStatSafetyBuffer = findViewById(R.id.tvStatSafetyBuffer);

        switchAdminTheme = findViewById(R.id.switchAdminTheme);
        btnAdminLogout = findViewById(R.id.btnAdminLogout);
        btnAddPreset = findViewById(R.id.btnAddPreset);
        btnSaveGlobalConfig = findViewById(R.id.btnSaveGlobalConfig);

        etConfigBuffer = findViewById(R.id.etConfigBuffer);
        etConfigTireWidth = findViewById(R.id.etConfigTireWidth);
        etConfigAlertRadius = findViewById(R.id.etConfigAlertRadius);

        presetsListContainer = findViewById(R.id.presetsListContainer);
        usersListContainer = findViewById(R.id.usersListContainer);
    }

    private void setupThemeSwitch() {
        int nightFlags = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        boolean currentlyNight = (nightFlags == Configuration.UI_MODE_NIGHT_YES);
        switchAdminTheme.setChecked(currentlyNight);
        switchAdminTheme.setText(currentlyNight ? "Night" : "Day");

        switchAdminTheme.setOnCheckedChangeListener((buttonView, isNightMode) -> {
            getSharedPreferences(VehicleProfileActivity.PREFS_NAME, MODE_PRIVATE)
                    .edit()
                    .putBoolean("night_mode_enabled", isNightMode)
                    .apply();

            AppCompatDelegate.setDefaultNightMode(
                    isNightMode ? AppCompatDelegate.MODE_NIGHT_YES : AppCompatDelegate.MODE_NIGHT_NO
            );
        });
    }

    private void setupListeners() {
        btnAdminLogout.setOnClickListener(v -> {
            mAuth.signOut();
            navigateToAuth();
        });

        btnAddPreset.setOnClickListener(v -> showPresetEditorDialog(null, "", 16.0));

        btnSaveGlobalConfig.setOnClickListener(v -> saveGlobalConfig());
    }

    // =========================================================================
    // 1. VEHICLE CLEARANCE PRESETS (CRUD)
    // =========================================================================
    private void loadVehiclePresets() {
        db.collection("vehicle_presets").get()
                .addOnSuccessListener(querySnapshot -> {
                    if (querySnapshot.isEmpty()) {
                        seedDefaultPresets();
                        return;
                    }
                    presetsListContainer.removeAllViews();
                    tvStatPresetsCount.setText(String.valueOf(querySnapshot.size()));

                    for (DocumentSnapshot doc : querySnapshot.getDocuments()) {
                        String id = doc.getId();
                        String name = doc.getString("name");
                        Double clearance = doc.getDouble("clearanceCm");
                        if (name != null && clearance != null) {
                            addPresetRowView(id, name, clearance);
                        }
                    }
                })
                .addOnFailureListener(e ->
                        Toast.makeText(this, "Error loading presets: " + e.getMessage(), Toast.LENGTH_SHORT).show());
    }

    private void seedDefaultPresets() {
        Map<String, Double> defaults = new HashMap<>();
        defaults.put("Hatchback", 14.0);
        defaults.put("Sedan", 16.0);
        defaults.put("Crossover", 18.0);
        defaults.put("SUV", 21.0);

        for (Map.Entry<String, Double> entry : defaults.entrySet()) {
            Map<String, Object> data = new HashMap<>();
            data.put("name", entry.getKey());
            data.put("clearanceCm", entry.getValue());
            data.put("updatedAt", FieldValue.serverTimestamp());
            db.collection("vehicle_presets").document(entry.getKey().toLowerCase(Locale.US)).set(data);
        }
        loadVehiclePresets();
    }

    private void addPresetRowView(String docId, String name, double clearanceCm) {
        int primaryText = resolveThemeColor(R.attr.rodvssTextPrimary);
        int goldColor = resolveThemeColor(R.attr.rodvssAccentGold);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackgroundResource(R.drawable.bg_preset_chip);
        row.setPadding(24, 18, 24, 18);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        params.bottomMargin = 14;
        row.setLayoutParams(params);

        LinearLayout infoCol = new LinearLayout(this);
        infoCol.setOrientation(LinearLayout.VERTICAL);
        infoCol.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView tvName = new TextView(this);
        tvName.setText(name);
        tvName.setTextColor(primaryText);
        tvName.setTextSize(14f);
        tvName.setTypeface(null, Typeface.BOLD);

        TextView tvClearance = new TextView(this);
        tvClearance.setText(String.format(Locale.US, "Standard Clearance: %.1f cm", clearanceCm));
        tvClearance.setTextColor(goldColor);
        tvClearance.setTextSize(12f);

        infoCol.addView(tvName);
        infoCol.addView(tvClearance);

        TextView btnEdit = new TextView(this);
        btnEdit.setText("Edit");
        btnEdit.setTextColor(goldColor);
        btnEdit.setTextSize(12f);
        btnEdit.setTypeface(null, Typeface.BOLD);
        btnEdit.setPadding(20, 10, 20, 10);
        btnEdit.setOnClickListener(v -> showPresetEditorDialog(docId, name, clearanceCm));

        TextView btnDelete = new TextView(this);
        btnDelete.setText("Delete");
        btnDelete.setTextColor(0xFFD9383A);
        btnDelete.setTextSize(12f);
        btnDelete.setTypeface(null, Typeface.BOLD);
        btnDelete.setPadding(20, 10, 10, 10);
        btnDelete.setOnClickListener(v -> confirmDeletePreset(docId, name));

        row.addView(infoCol);
        row.addView(btnEdit);
        row.addView(btnDelete);
        presetsListContainer.addView(row);
    }

    private void showPresetEditorDialog(String docId, String currentName, double currentClearance) {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(50, 30, 50, 10);

        EditText etName = new EditText(this);
        etName.setHint("Category Name (e.g., Pickup Truck)");
        etName.setText(currentName);
        layout.addView(etName);

        EditText etClearance = new EditText(this);
        etClearance.setHint("Ground Clearance in cm (e.g., 23.0)");
        etClearance.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        if (!TextUtils.isEmpty(currentName)) {
            etClearance.setText(String.format(Locale.US, "%.1f", currentClearance));
        }
        layout.addView(etClearance);

        new AlertDialog.Builder(this)
                .setTitle(docId == null ? "Add Vehicle Preset" : "Edit Vehicle Preset")
                .setView(layout)
                .setPositiveButton("Save", (dialog, which) -> {
                    String name = etName.getText().toString().trim();
                    String clearStr = etClearance.getText().toString().trim();
                    if (TextUtils.isEmpty(name) || TextUtils.isEmpty(clearStr)) {
                        Toast.makeText(this, "Both fields are required.", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    double val;
                    try {
                        val = Double.parseDouble(clearStr);
                    } catch (NumberFormatException e) {
                        Toast.makeText(this, "Invalid clearance number.", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if (val < 5.0 || val > 50.0) {
                        Toast.makeText(this, "Clearance must be between 5 and 50 cm.", Toast.LENGTH_SHORT).show();
                        return;
                    }

                    String targetId = (docId != null) ? docId : name.toLowerCase(Locale.US).replaceAll("\\s+", "_");
                    Map<String, Object> data = new HashMap<>();
                    data.put("name", name);
                    data.put("clearanceCm", val);
                    data.put("updatedAt", FieldValue.serverTimestamp());

                    db.collection("vehicle_presets").document(targetId)
                            .set(data, SetOptions.merge())
                            .addOnSuccessListener(unused -> {
                                Toast.makeText(this, "Preset saved!", Toast.LENGTH_SHORT).show();
                                loadVehiclePresets();
                            });
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void confirmDeletePreset(String docId, String name) {
        new AlertDialog.Builder(this)
                .setTitle("Delete Preset")
                .setMessage("Remove '" + name + "' from standard vehicle presets?")
                .setPositiveButton("Delete", (dialog, which) ->
                        db.collection("vehicle_presets").document(docId).delete()
                                .addOnSuccessListener(unused -> {
                                    Toast.makeText(this, "Preset removed.", Toast.LENGTH_SHORT).show();
                                    loadVehiclePresets();
                                }))
                .setNegativeButton("Cancel", null)
                .show();
    }

    // =========================================================================
    // 2. GLOBAL SYSTEM SAFETY THRESHOLDS
    // =========================================================================
    private void loadGlobalConfig() {
        db.collection("system_config").document("global").get()
                .addOnSuccessListener(snapshot -> {
                    if (snapshot.exists()) {
                        Double buffer = snapshot.getDouble("safetyBufferCm");
                        Double tireWidth = snapshot.getDouble("potholeTireWidthCm");
                        Long radius = snapshot.getLong("proximityAlertMeters");

                        if (buffer != null) {
                            etConfigBuffer.setText(String.format(Locale.US, "%.1f", buffer));
                            tvStatSafetyBuffer.setText(String.format(Locale.US, "%.1f cm", buffer));
                        }
                        if (tireWidth != null) {
                            etConfigTireWidth.setText(String.format(Locale.US, "%.1f", tireWidth));
                        }
                        if (radius != null) {
                            etConfigAlertRadius.setText(String.valueOf(radius));
                        }
                    }
                });
    }

    private void saveGlobalConfig() {
        String bufStr = etConfigBuffer.getText() != null ? etConfigBuffer.getText().toString().trim() : "";
        String tireStr = etConfigTireWidth.getText() != null ? etConfigTireWidth.getText().toString().trim() : "";
        String radStr = etConfigAlertRadius.getText() != null ? etConfigAlertRadius.getText().toString().trim() : "";

        try {
            double buffer = Double.parseDouble(bufStr);
            double tireWidth = Double.parseDouble(tireStr);
            int radius = Integer.parseInt(radStr);

            Map<String, Object> config = new HashMap<>();
            config.put("safetyBufferCm", buffer);
            config.put("potholeTireWidthCm", tireWidth);
            config.put("proximityAlertMeters", radius);
            config.put("updatedBy", currentAdmin.getEmail());
            config.put("updatedAt", FieldValue.serverTimestamp());

            db.collection("system_config").document("global")
                    .set(config, SetOptions.merge())
                    .addOnSuccessListener(unused -> {
                        tvStatSafetyBuffer.setText(String.format(Locale.US, "%.1f cm", buffer));
                        Toast.makeText(this, "Global safety thresholds updated!", Toast.LENGTH_SHORT).show();
                    })
                    .addOnFailureListener(e ->
                            Toast.makeText(this, "Failed to update: " + e.getMessage(), Toast.LENGTH_SHORT).show());
        } catch (NumberFormatException e) {
            Toast.makeText(this, "Enter valid numeric threshold values.", Toast.LENGTH_SHORT).show();
        }
    }

    // =========================================================================
    // 3. REGISTERED ACCOUNTS & ROLE GOVERNANCE
    // =========================================================================
    private void loadRegisteredUsers() {
        db.collection("users").get()
                .addOnSuccessListener(querySnapshot -> {
                    usersListContainer.removeAllViews();
                    tvStatUsersCount.setText(String.valueOf(querySnapshot.size()));

                    for (DocumentSnapshot doc : querySnapshot.getDocuments()) {
                        String uid = doc.getId();
                        String email = doc.getString("email");
                        String fullName = doc.getString("fullName");
                        String role = doc.getString("role") != null ? doc.getString("role") : "driver";
                        String status = doc.getString("status") != null ? doc.getString("status") : "active";
                        String vehicle = doc.getString("vehicleName");

                        addUserRowView(uid, fullName, email, role, status, vehicle);
                    }
                })
                .addOnFailureListener(e ->
                        Toast.makeText(this, "Error loading accounts: " + e.getMessage(), Toast.LENGTH_SHORT).show());
    }

    private void addUserRowView(String uid, String fullName, String email, String role, String status, String vehicle) {
        int primaryText = resolveThemeColor(R.attr.rodvssTextPrimary);
        int secondaryText = resolveThemeColor(R.attr.rodvssTextSecondary);
        int goldColor = resolveThemeColor(R.attr.rodvssAccentGold);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundResource(R.drawable.bg_preset_chip);
        card.setPadding(24, 20, 24, 20);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        params.bottomMargin = 14;
        card.setLayoutParams(params);

        String displayTitle = (!TextUtils.isEmpty(fullName) ? fullName : "User")
                + "  [" + role.toUpperCase(Locale.US) + "]";

        TextView tvTitle = new TextView(this);
        tvTitle.setText(displayTitle);
        tvTitle.setTextColor("admin".equalsIgnoreCase(role) ? goldColor : primaryText);
        tvTitle.setTextSize(14f);
        tvTitle.setTypeface(null, Typeface.BOLD);

        TextView tvEmail = new TextView(this);
        tvEmail.setText(email != null ? email : uid);
        tvEmail.setTextColor(secondaryText);
        tvEmail.setTextSize(12f);

        String vehicleInfo = !TextUtils.isEmpty(vehicle) ? "Vehicle: " + vehicle : "Vehicle: Not configured";
        TextView tvMeta = new TextView(this);
        tvMeta.setText(vehicleInfo + "  •  Status: " + status.toUpperCase(Locale.US));
        tvMeta.setTextColor("suspended".equalsIgnoreCase(status) ? 0xFFD9383A : 0xFF2E9E5B);
        tvMeta.setTextSize(11f);
        tvMeta.setTypeface(null, Typeface.BOLD);

        card.addView(tvTitle);
        card.addView(tvEmail);
        card.addView(tvMeta);

        if (!uid.equals(currentAdmin.getUid())) {
            LinearLayout actionsRow = new LinearLayout(this);
            actionsRow.setOrientation(LinearLayout.HORIZONTAL);
            actionsRow.setPadding(0, 14, 0, 0);

            boolean isSuspended = "suspended".equalsIgnoreCase(status);
            TextView btnToggleStatus = new TextView(this);
            btnToggleStatus.setText(isSuspended ? "Activate Account" : "Suspend Account");
            btnToggleStatus.setTextColor(isSuspended ? 0xFF2E9E5B : 0xFFD9383A);
            btnToggleStatus.setTextSize(12f);
            btnToggleStatus.setTypeface(null, Typeface.BOLD);
            btnToggleStatus.setPadding(0, 8, 32, 8);
            btnToggleStatus.setOnClickListener(v -> {
                String nextStatus = isSuspended ? "active" : "suspended";
                db.collection("users").document(uid).update("status", nextStatus)
                        .addOnSuccessListener(unused -> {
                            Toast.makeText(this, "Account marked " + nextStatus, Toast.LENGTH_SHORT).show();
                            loadRegisteredUsers();
                        });
            });

            boolean isAdmin = "admin".equalsIgnoreCase(role);
            TextView btnToggleRole = new TextView(this);
            btnToggleRole.setText(isAdmin ? "Revoke Admin" : "Make Admin");
            btnToggleRole.setTextColor(goldColor);
            btnToggleRole.setTextSize(12f);
            btnToggleRole.setTypeface(null, Typeface.BOLD);
            btnToggleRole.setPadding(0, 8, 0, 8);
            btnToggleRole.setOnClickListener(v -> {
                String nextRole = isAdmin ? "driver" : "admin";
                db.collection("users").document(uid).update("role", nextRole)
                        .addOnSuccessListener(unused -> {
                            Toast.makeText(this, "Role updated to " + nextRole, Toast.LENGTH_SHORT).show();
                            loadRegisteredUsers();
                        });
            });

            actionsRow.addView(btnToggleStatus);
            actionsRow.addView(btnToggleRole);
            card.addView(actionsRow);
        }

        usersListContainer.addView(card);
    }

    private int resolveThemeColor(int attrResId) {
        TypedValue typedValue = new TypedValue();
        getTheme().resolveAttribute(attrResId, typedValue, true);
        return typedValue.data;
    }

    private void navigateToAuth() {
        Intent intent = new Intent(AdminDashboardActivity.this, AuthActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }
}