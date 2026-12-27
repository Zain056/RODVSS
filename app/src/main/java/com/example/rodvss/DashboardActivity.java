package com.example.rodvss;

import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.database.Cursor;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.MediaController;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.VideoView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.appcompat.widget.AppCompatButton;
import androidx.appcompat.widget.SwitchCompat;

import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.FirebaseFirestore;

import java.util.Locale;

public class DashboardActivity extends AppCompatActivity {

    private TextView tvVehicleBadge, tvSavedVehicleType, tvSavedSafetyBuffer;
    private TextView tvFileMetadata, tvVideoStatus;
    private LinearLayout tvVideoPlaceholder;
    private ImageView imgVideoStatusDot;
    private FrameLayout videoDropzoneContainer;
    private VideoView dashcamVideoView;
    private SwitchCompat switchThemeMode;
    private BottomNavigationView bottomNavigation;

    private ActivityResultLauncher<String> videoPickerLauncher;
    private ActivityResultLauncher<Intent> cameraCaptureLauncher;

    private AlertDialog vehicleSetupDialog;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        SharedPreferences prefs = getSharedPreferences(VehicleProfileActivity.PREFS_NAME, MODE_PRIVATE);
        boolean isNight = prefs.getBoolean("night_mode_enabled", false);
        AppCompatDelegate.setDefaultNightMode(
                isNight ? AppCompatDelegate.MODE_NIGHT_YES : AppCompatDelegate.MODE_NIGHT_NO
        );

        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_dashboard);

        if (FirebaseAuth.getInstance().getCurrentUser() == null) {
            startActivity(new Intent(this, AuthActivity.class));
            finish();
            return;
        }

        initViews();
        setupVideoLaunchers();
        setupListeners();
    }

    @Override
    protected void onResume() {
        super.onResume();
        bottomNavigation.setSelectedItemId(R.id.nav_dashboard);
        verifyAndLoadVehicleProfile();
    }

    private void initViews() {
        tvVehicleBadge = findViewById(R.id.tvVehicleBadge);
        tvSavedVehicleType = findViewById(R.id.tvSavedVehicleType);
        tvSavedSafetyBuffer = findViewById(R.id.tvSavedSafetyBuffer);

        videoDropzoneContainer = findViewById(R.id.videoDropzoneContainer);
        tvVideoPlaceholder = findViewById(R.id.tvVideoPlaceholder);
        imgVideoStatusDot = findViewById(R.id.imgVideoStatusDot);
        tvFileMetadata = findViewById(R.id.tvFileMetadata);
        tvVideoStatus = findViewById(R.id.tvVideoStatus);
        dashcamVideoView = findViewById(R.id.dashcamVideoView);

        switchThemeMode = findViewById(R.id.switchThemeMode);
        bottomNavigation = findViewById(R.id.bottomNavigation);

        int nightFlags = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        boolean currentlyNight = (nightFlags == Configuration.UI_MODE_NIGHT_YES);
        switchThemeMode.setChecked(currentlyNight);
        switchThemeMode.setText(currentlyNight ? "Night" : "Day");

        MediaController mediaController = new MediaController(this);
        mediaController.setAnchorView(dashcamVideoView);
        dashcamVideoView.setMediaController(mediaController);
    }

    private void setupVideoLaunchers() {
        videoPickerLauncher = registerForActivityResult(
                new ActivityResultContracts.GetContent(),
                uri -> {
                    if (uri != null) {
                        validateAndLoadVideo(uri, "Local File");
                    }
                }
        );

        cameraCaptureLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                        Uri videoUri = result.getData().getData();
                        if (videoUri != null) {
                            validateAndLoadVideo(videoUri, "Camera Clip");
                        }
                    }
                }
        );
    }

    private void setupListeners() {
        AppCompatButton btnSelectVideo = findViewById(R.id.btnSelectVideo);
        AppCompatButton btnUseCamera = findViewById(R.id.btnUseCamera);
        AppCompatButton btnEditVehicle = findViewById(R.id.btnEditVehicle);
        AppCompatButton btnExpandMap = findViewById(R.id.btnExpandMap);

        videoDropzoneContainer.setOnClickListener(v -> videoPickerLauncher.launch("video/*"));
        btnSelectVideo.setOnClickListener(v -> videoPickerLauncher.launch("video/*"));

        btnUseCamera.setOnClickListener(v -> {
            Intent cameraIntent = new Intent(MediaStore.ACTION_VIDEO_CAPTURE);
            if (cameraIntent.resolveActivity(getPackageManager()) != null) {
                cameraCaptureLauncher.launch(cameraIntent);
            } else {
                Toast.makeText(this, "No camera app available on device", Toast.LENGTH_SHORT).show();
            }
        });

        btnEditVehicle.setOnClickListener(v -> openVehicleProfile());

        btnExpandMap.setOnClickListener(v ->
                Toast.makeText(this, "Extended Map Screen coming soon", Toast.LENGTH_SHORT).show()
        );

        switchThemeMode.setOnCheckedChangeListener((buttonView, isNightMode) -> {
            getSharedPreferences(VehicleProfileActivity.PREFS_NAME, MODE_PRIVATE)
                    .edit()
                    .putBoolean("night_mode_enabled", isNightMode)
                    .apply();

            AppCompatDelegate.setDefaultNightMode(
                    isNightMode ? AppCompatDelegate.MODE_NIGHT_YES : AppCompatDelegate.MODE_NIGHT_NO
            );
        });

        bottomNavigation.setOnItemSelectedListener(item -> {
            int id = item.getItemId();
            if (id == R.id.nav_dashboard) {
                return true;
            } else if (id == R.id.nav_vehicle) {
                openVehicleProfile();
                return true;
            } else if (id == R.id.nav_map) {
                Toast.makeText(this, "Extended Map View — Upcoming Feature", Toast.LENGTH_SHORT).show();
                return false;
            } else if (id == R.id.nav_settings) {
                openDriverProfile();
                return true;
            }
            return false;
        });
    }

    private void verifyAndLoadVehicleProfile() {
        SharedPreferences prefs = getSharedPreferences(VehicleProfileActivity.PREFS_NAME, MODE_PRIVATE);
        String vehicleName = prefs.getString(VehicleProfileActivity.KEY_VEHICLE_NAME, null);
        float clearanceCm = prefs.getFloat(VehicleProfileActivity.KEY_CLEARANCE_CM, -1f);

        if (vehicleName != null && clearanceCm > 0) {
            dismissSetupDialogIfShowing();
            updateVehicleUi(vehicleName, clearanceCm);
            return;
        }

        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) return;

        tvVehicleBadge.setText("No Vehicle Set");
        tvSavedVehicleType.setText("Vehicle Profile Not Configured");
        tvSavedSafetyBuffer.setText("Set your ground clearance to activate passability alerts");

        FirebaseFirestore.getInstance()
                .collection("users")
                .document(user.getUid())
                .get()
                .addOnSuccessListener(doc -> {
                    if (doc.exists() && doc.contains("groundClearanceCm")) {
                        String remoteName = doc.getString("vehicleName");
                        Double remoteClearance = doc.getDouble("groundClearanceCm");
                        if (remoteName != null && remoteClearance != null && remoteClearance > 0) {
                            prefs.edit()
                                    .putString(VehicleProfileActivity.KEY_VEHICLE_NAME, remoteName)
                                    .putFloat(VehicleProfileActivity.KEY_CLEARANCE_CM, remoteClearance.floatValue())
                                    .apply();
                            dismissSetupDialogIfShowing();
                            updateVehicleUi(remoteName, remoteClearance.floatValue());
                            return;
                        }
                    }
                    showMissingVehiclePopup();
                })
                .addOnFailureListener(e -> showMissingVehiclePopup());
    }

    private void updateVehicleUi(String vehicleName, float clearanceCm) {
        SharedPreferences prefs = getSharedPreferences(VehicleProfileActivity.PREFS_NAME, MODE_PRIVATE);
        float defaultBuffer = prefs.getFloat(VehicleProfileActivity.KEY_SAFETY_BUFFER_CM, 1.0f);
        float activeBuffer = prefs.getFloat(DriverProfileActivity.KEY_PERSONAL_BUFFER, defaultBuffer);
        boolean imperial = prefs.getBoolean(DriverProfileActivity.KEY_IMPERIAL_UNITS, false);

        if (imperial) {
            double clearanceIn = clearanceCm / 2.54;
            tvVehicleBadge.setText(String.format(Locale.US, "%s (%.1f in)", vehicleName, clearanceIn));
            tvSavedVehicleType.setText(String.format(Locale.US, "%s — %.1f in Ground Clearance",
                    vehicleName, clearanceIn));
        } else {
            tvVehicleBadge.setText(String.format(Locale.US, "%s (%.1f cm)", vehicleName, clearanceCm));
            tvSavedVehicleType.setText(String.format(Locale.US, "%s — %.1f cm Ground Clearance",
                    vehicleName, clearanceCm));
        }

        tvSavedSafetyBuffer.setText(String.format(Locale.US, "Safety Margin Buffer: ±%.1f cm Active", activeBuffer));
    }

    private void showMissingVehiclePopup() {
        if (isFinishing() || isDestroyed()) return;
        if (vehicleSetupDialog != null && vehicleSetupDialog.isShowing()) return;

        vehicleSetupDialog = new AlertDialog.Builder(this)
                .setTitle("Vehicle Profile Required")
                .setMessage("You haven't set up your vehicle profile yet. Please set your vehicle's ground clearance first so RODVSS can accurately check road obstacles.")
                .setCancelable(false)
                .setPositiveButton("Set Your Vehicle Profile", (dialog, which) -> openVehicleProfile())
                .create();

        vehicleSetupDialog.show();
    }

    private void dismissSetupDialogIfShowing() {
        if (vehicleSetupDialog != null && vehicleSetupDialog.isShowing()) {
            vehicleSetupDialog.dismiss();
        }
    }

    private void validateAndLoadVideo(Uri uri, String sourceLabel) {
        String fileName = "dashcam_clip.mp4";
        long fileSizeBytes = 0;

        try (Cursor cursor = getContentResolver().query(uri, null, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                int sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE);
                if (nameIndex != -1) fileName = cursor.getString(nameIndex);
                if (sizeIndex != -1) fileSizeBytes = cursor.getLong(sizeIndex);
            }
        }

        String lowerName = fileName.toLowerCase(Locale.ROOT);
        if (!lowerName.endsWith(".mp4") && !lowerName.endsWith(".avi") && !lowerName.endsWith(".mkv")) {
            Toast.makeText(this, "Unsupported format. Please select an .mp4 or .avi clip.", Toast.LENGTH_LONG).show();
            return;
        }

        double sizeMb = fileSizeBytes / (1024.0 * 1024.0);
        tvFileMetadata.setText(String.format(Locale.US, "%s (%.1f MB)", fileName, sizeMb));
        tvVideoStatus.setText(sourceLabel + " Loaded");
        tvVideoStatus.setTextColor(Color.parseColor("#2E9E5B"));
        imgVideoStatusDot.setImageResource(R.drawable.dot_green);

        tvVideoPlaceholder.setVisibility(View.GONE);
        dashcamVideoView.setVisibility(View.VISIBLE);

        dashcamVideoView.setVideoURI(uri);
        dashcamVideoView.setOnPreparedListener(mp -> {
            mp.setLooping(true);
            dashcamVideoView.start();
        });
    }

    private void openVehicleProfile() {
        startActivity(new Intent(DashboardActivity.this, VehicleProfileActivity.class));
    }

    private void openDriverProfile() {
        startActivity(new Intent(DashboardActivity.this, DriverProfileActivity.class));
    }
}