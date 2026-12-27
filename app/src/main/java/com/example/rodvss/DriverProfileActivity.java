package com.example.rodvss;

import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.os.Bundle;
import android.text.TextUtils;
import android.widget.ImageButton;
import android.widget.SeekBar;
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
import com.google.firebase.auth.UserInfo;
import com.google.firebase.auth.UserProfileChangeRequest;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.SetOptions;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

public class DriverProfileActivity extends AppCompatActivity {

    public static final String KEY_PERSONAL_BUFFER = "personal_safety_buffer_cm";
    public static final String KEY_AUDIO_ALERTS = "pref_audio_alerts";
    public static final String KEY_PROXIMITY_ALERTS = "pref_proximity_alerts";
    public static final String KEY_IMPERIAL_UNITS = "pref_imperial_units";

    private FirebaseAuth mAuth;
    private FirebaseFirestore db;
    private FirebaseUser currentUser;
    private SharedPreferences prefs;
    private SharedPreferences sessionPrefs;

    private TextView tvAvatarInitials, tvProfileEmail, tvVerificationStatus, tvProviderBadge;
    private TextView tvProfileVehicleSummary, tvProfileBufferSummary, tvPersonalBufferValue;
    private TextInputEditText etProfileName;
    private SeekBar seekPersonalBuffer;
    private SwitchCompat switchProfileTheme, switchAudioAlerts, switchProximityAlerts, switchImperialUnits, switchKeepSignedIn;
    private AppCompatButton btnUpdateName, btnManageVehicle, btnResetPassword, btnProfileSignOut;
    private ImageButton btnBackToDashboard;

    private float activeClearanceCm = 16.0f;
    private String activeVehicleName = "Sedan";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        prefs = getSharedPreferences(VehicleProfileActivity.PREFS_NAME, MODE_PRIVATE);
        sessionPrefs = getSharedPreferences("rodvss_session", MODE_PRIVATE);

        boolean isNight = prefs.getBoolean("night_mode_enabled", false);
        AppCompatDelegate.setDefaultNightMode(
                isNight ? AppCompatDelegate.MODE_NIGHT_YES : AppCompatDelegate.MODE_NIGHT_NO
        );

        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_driver_profile);

        mAuth = FirebaseAuth.getInstance();
        db = FirebaseFirestore.getInstance();
        currentUser = mAuth.getCurrentUser();

        if (currentUser == null) {
            navigateToAuth();
            return;
        }

        bindViews();
        populateUserData();
        populatePreferences();
        setupListeners();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshVehicleSummary();
    }

    private void bindViews() {
        btnBackToDashboard = findViewById(R.id.btnBackToDashboard);
        switchProfileTheme = findViewById(R.id.switchProfileTheme);

        tvAvatarInitials = findViewById(R.id.tvAvatarInitials);
        tvProfileEmail = findViewById(R.id.tvProfileEmail);
        tvVerificationStatus = findViewById(R.id.tvVerificationStatus);
        tvProviderBadge = findViewById(R.id.tvProviderBadge);
        etProfileName = findViewById(R.id.etProfileName);
        btnUpdateName = findViewById(R.id.btnUpdateName);

        tvProfileVehicleSummary = findViewById(R.id.tvProfileVehicleSummary);
        tvProfileBufferSummary = findViewById(R.id.tvProfileBufferSummary);
        btnManageVehicle = findViewById(R.id.btnManageVehicle);

        tvPersonalBufferValue = findViewById(R.id.tvPersonalBufferValue);
        seekPersonalBuffer = findViewById(R.id.seekPersonalBuffer);
        switchAudioAlerts = findViewById(R.id.switchAudioAlerts);
        switchProximityAlerts = findViewById(R.id.switchProximityAlerts);
        switchImperialUnits = findViewById(R.id.switchImperialUnits);

        switchKeepSignedIn = findViewById(R.id.switchKeepSignedIn);
        btnResetPassword = findViewById(R.id.btnResetPassword);
        btnProfileSignOut = findViewById(R.id.btnProfileSignOut);
    }

    private void populateUserData() {
        String email = currentUser.getEmail() != null ? currentUser.getEmail() : "Driver Account";
        String name = !TextUtils.isEmpty(currentUser.getDisplayName()) ? currentUser.getDisplayName() : "Driver";

        tvProfileEmail.setText(email);
        etProfileName.setText(name);
        tvAvatarInitials.setText(extractInitials(name));

        // Verification status
        if (currentUser.isEmailVerified()) {
            tvVerificationStatus.setText("● Verified Account");
            tvVerificationStatus.setTextColor(0xFF2E9E5B);
        } else {
            tvVerificationStatus.setText("● Unverified (Tap to Resend)");
            tvVerificationStatus.setTextColor(0xFFD9383A);
            tvVerificationStatus.setOnClickListener(v -> {
                currentUser.sendEmailVerification().addOnSuccessListener(unused ->
                        Toast.makeText(this, "Verification email sent to " + email, Toast.LENGTH_SHORT).show());
            });
        }

        // Sign-in provider detection
        String providerLabel = "• Email Auth";
        for (UserInfo info : currentUser.getProviderData()) {
            if ("google.com".equals(info.getProviderId())) {
                providerLabel = "• Google Account";
                break;
            }
        }
        tvProviderBadge.setText(providerLabel);

        // Fetch latest display name from Firestore if set
        db.collection("users").document(currentUser.getUid()).get()
                .addOnSuccessListener(doc -> {
                    if (doc.exists() && !TextUtils.isEmpty(doc.getString("fullName"))) {
                        String fsName = doc.getString("fullName");
                        etProfileName.setText(fsName);
                        tvAvatarInitials.setText(extractInitials(fsName));
                    }
                });
    }

    private void populatePreferences() {
        // Theme switch
        int nightFlags = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        boolean currentlyNight = (nightFlags == Configuration.UI_MODE_NIGHT_YES);
        switchProfileTheme.setChecked(currentlyNight);
        switchProfileTheme.setText(currentlyNight ? "Night" : "Day");

        // Personal buffer (range 0.5 cm to 3.0 cm -> progress 0..25 maps to 0.5 + progress * 0.1)
        float defaultBuffer = prefs.getFloat(VehicleProfileActivity.KEY_SAFETY_BUFFER_CM, 1.0f);
        float savedBuffer = prefs.getFloat(KEY_PERSONAL_BUFFER, defaultBuffer);
        int progress = Math.max(0, Math.min(25, Math.round((savedBuffer - 0.5f) * 10f)));
        seekPersonalBuffer.setProgress(progress);
        tvPersonalBufferValue.setText(String.format(Locale.US, "±%.1f cm", savedBuffer));

        switchAudioAlerts.setChecked(prefs.getBoolean(KEY_AUDIO_ALERTS, true));
        switchProximityAlerts.setChecked(prefs.getBoolean(KEY_PROXIMITY_ALERTS, true));
        switchImperialUnits.setChecked(prefs.getBoolean(KEY_IMPERIAL_UNITS, false));
        switchKeepSignedIn.setChecked(sessionPrefs.getBoolean("keep_signed_in", true));

        refreshVehicleSummary();
    }

    private void refreshVehicleSummary() {
        activeVehicleName = prefs.getString(VehicleProfileActivity.KEY_VEHICLE_NAME, "Sedan");
        activeClearanceCm = prefs.getFloat(VehicleProfileActivity.KEY_CLEARANCE_CM, 16.0f);
        float buffer = prefs.getFloat(KEY_PERSONAL_BUFFER,
                prefs.getFloat(VehicleProfileActivity.KEY_SAFETY_BUFFER_CM, 1.0f));
        boolean imperial = prefs.getBoolean(KEY_IMPERIAL_UNITS, false);

        if (imperial) {
            double clearanceIn = activeClearanceCm / 2.54;
            double effectiveIn = Math.max(0, (activeClearanceCm - buffer) / 2.54);
            tvProfileVehicleSummary.setText(String.format(Locale.US, "%s — %.1f in Clearance", activeVehicleName, clearanceIn));
            tvProfileBufferSummary.setText(String.format(Locale.US, "Effective Clearance: %.1f in (Buffer: ±%.1f cm)", effectiveIn, buffer));
        } else {
            double effectiveCm = Math.max(0, activeClearanceCm - buffer);
            tvProfileVehicleSummary.setText(String.format(Locale.US, "%s — %.1f cm Clearance", activeVehicleName, activeClearanceCm));
            tvProfileBufferSummary.setText(String.format(Locale.US, "Effective Clearance: %.1f cm (Buffer: ±%.1f cm)", effectiveCm, buffer));
        }
    }

    private void setupListeners() {
        btnBackToDashboard.setOnClickListener(v -> finish());

        switchProfileTheme.setOnCheckedChangeListener((buttonView, isNightMode) -> {
            prefs.edit().putBoolean("night_mode_enabled", isNightMode).apply();
            AppCompatDelegate.setDefaultNightMode(
                    isNightMode ? AppCompatDelegate.MODE_NIGHT_YES : AppCompatDelegate.MODE_NIGHT_NO
            );
        });

        btnUpdateName.setOnClickListener(v -> updateDriverName());

        btnManageVehicle.setOnClickListener(v ->
                startActivity(new Intent(DriverProfileActivity.this, VehicleProfileActivity.class))
        );

        seekPersonalBuffer.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                float bufferCm = 0.5f + (progress * 0.1f);
                tvPersonalBufferValue.setText(String.format(Locale.US, "±%.1f cm", bufferCm));
                prefs.edit().putFloat(KEY_PERSONAL_BUFFER, bufferCm).apply();
                refreshVehicleSummary();
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {}

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
                Toast.makeText(DriverProfileActivity.this, "Safety margin updated", Toast.LENGTH_SHORT).show();
            }
        });

        switchAudioAlerts.setOnCheckedChangeListener((btn, checked) ->
                prefs.edit().putBoolean(KEY_AUDIO_ALERTS, checked).apply());

        switchProximityAlerts.setOnCheckedChangeListener((btn, checked) ->
                prefs.edit().putBoolean(KEY_PROXIMITY_ALERTS, checked).apply());

        switchImperialUnits.setOnCheckedChangeListener((btn, checked) -> {
            prefs.edit().putBoolean(KEY_IMPERIAL_UNITS, checked).apply();
            refreshVehicleSummary();
        });

        switchKeepSignedIn.setOnCheckedChangeListener((btn, checked) ->
                sessionPrefs.edit().putBoolean("keep_signed_in", checked).apply());

        btnResetPassword.setOnClickListener(v -> sendPasswordReset());

        btnProfileSignOut.setOnClickListener(v -> confirmAndSignOut());
    }

    private void updateDriverName() {
        String newName = etProfileName.getText() != null ? etProfileName.getText().toString().trim() : "";
        if (TextUtils.isEmpty(newName)) {
            etProfileName.setError("Enter a valid name");
            return;
        }

        btnUpdateName.setEnabled(false);

        UserProfileChangeRequest profileUpdate = new UserProfileChangeRequest.Builder()
                .setDisplayName(newName)
                .build();

        currentUser.updateProfile(profileUpdate).addOnCompleteListener(task -> {
            Map<String, Object> updates = new HashMap<>();
            updates.put("fullName", newName);
            updates.put("updatedAt", FieldValue.serverTimestamp());

            db.collection("users").document(currentUser.getUid())
                    .set(updates, SetOptions.merge())
                    .addOnSuccessListener(unused -> {
                        btnUpdateName.setEnabled(true);
                        tvAvatarInitials.setText(extractInitials(newName));
                        Toast.makeText(this, "Driver profile updated!", Toast.LENGTH_SHORT).show();
                    })
                    .addOnFailureListener(e -> {
                        btnUpdateName.setEnabled(true);
                        Toast.makeText(this, "Update failed: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                    });
        });
    }

    private void sendPasswordReset() {
        String email = currentUser.getEmail();
        if (TextUtils.isEmpty(email)) {
            Toast.makeText(this, "No email linked to this account.", Toast.LENGTH_SHORT).show();
            return;
        }

        new AlertDialog.Builder(this)
                .setTitle("Reset Password")
                .setMessage("Send a password reset link to " + email + "?")
                .setPositiveButton("Send Link", (dialog, which) ->
                        mAuth.sendPasswordResetEmail(email)
                                .addOnSuccessListener(unused ->
                                        Toast.makeText(this, "Password reset email sent!", Toast.LENGTH_LONG).show())
                                .addOnFailureListener(e ->
                                        Toast.makeText(this, "Error: " + e.getMessage(), Toast.LENGTH_SHORT).show()))
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void confirmAndSignOut() {
        new AlertDialog.Builder(this)
                .setTitle("Sign Out")
                .setMessage("Are you sure you want to sign out of RODVSS?")
                .setPositiveButton("Sign Out", (dialog, which) -> {
                    prefs.edit()
                            .remove(VehicleProfileActivity.KEY_VEHICLE_NAME)
                            .remove(VehicleProfileActivity.KEY_CLEARANCE_CM)
                            .apply();
                    mAuth.signOut();
                    navigateToAuth();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private String extractInitials(String name) {
        if (TextUtils.isEmpty(name)) return "DR";
        String[] parts = name.trim().split("\\s+");
        if (parts.length == 1) {
            return parts[0].substring(0, Math.min(2, parts[0].length())).toUpperCase(Locale.US);
        }
        return ("" + parts[0].charAt(0) + parts[parts.length - 1].charAt(0)).toUpperCase(Locale.US);
    }

    private void navigateToAuth() {
        Intent intent = new Intent(DriverProfileActivity.this, AuthActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }
}