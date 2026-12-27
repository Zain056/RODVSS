package com.example.rodvss;

import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.text.TextUtils;
import android.util.Patterns;
import android.util.TypedValue;
import android.view.View;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.appcompat.widget.AppCompatButton;
import androidx.appcompat.widget.SwitchCompat;
import androidx.core.content.ContextCompat;
import androidx.credentials.Credential;
import androidx.credentials.CredentialManager;
import androidx.credentials.CredentialManagerCallback;
import androidx.credentials.CustomCredential;
import androidx.credentials.GetCredentialRequest;
import androidx.credentials.GetCredentialResponse;
import androidx.credentials.exceptions.GetCredentialException;

import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption;
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.google.firebase.auth.AuthCredential;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.auth.GoogleAuthProvider;
import com.google.firebase.auth.UserProfileChangeRequest;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.SetOptions;

import java.util.HashMap;
import java.util.Map;

public class AuthActivity extends AppCompatActivity {

    private FirebaseAuth mAuth;
    private FirebaseFirestore db;
    private CredentialManager credentialManager;
    private SharedPreferences sessionPrefs;

    private TextView roleDriverTab, roleAdminTab, tvAuthSubtitle, tvAdminNotice;
    private LinearLayout authModeTabsContainer, googleAuthSection;
    private TextView tabLogin, tabRegister, tvError;
    private TextInputLayout tilFullName, tilEmail, tilPassword, tilConfirmPassword;
    private TextInputEditText etFullName, etEmail, etPassword, etConfirmPassword;
    private CheckBox cbKeepSignedIn;
    private AppCompatButton btnSubmit;
    private LinearLayout btnGoogleSignIn;
    private SwitchCompat switchThemeMode;
    private ProgressBar progressBar;

    private boolean isAdminPortalMode = false;
    private boolean isLoginMode = true;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        SharedPreferences themePrefs = getSharedPreferences(VehicleProfileActivity.PREFS_NAME, MODE_PRIVATE);
        boolean isNight = themePrefs.getBoolean("night_mode_enabled", false);
        AppCompatDelegate.setDefaultNightMode(
                isNight ? AppCompatDelegate.MODE_NIGHT_YES : AppCompatDelegate.MODE_NIGHT_NO
        );

        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_auth);

        mAuth = FirebaseAuth.getInstance();
        db = FirebaseFirestore.getInstance();
        credentialManager = CredentialManager.create(this);
        sessionPrefs = getSharedPreferences("rodvss_session", MODE_PRIVATE);

        initViews();
        setupListeners();
    }

    @Override
    protected void onStart() {
        super.onStart();
        FirebaseUser currentUser = mAuth.getCurrentUser();
        boolean keepSignedIn = sessionPrefs.getBoolean("keep_signed_in", true);

        if (currentUser != null) {
            if (!keepSignedIn) {
                mAuth.signOut();
                return;
            }
            setLoading(true);
            currentUser.reload().addOnCompleteListener(task -> {
                if (mAuth.getCurrentUser() != null) {
                    routeUserByRole(mAuth.getCurrentUser(), false, false);
                } else {
                    setLoading(false);
                }
            });
        }
    }

    private void initViews() {
        roleDriverTab = findViewById(R.id.roleDriverTab);
        roleAdminTab = findViewById(R.id.roleAdminTab);
        tvAuthSubtitle = findViewById(R.id.tvAuthSubtitle);
        tvAdminNotice = findViewById(R.id.tvAdminNotice);

        authModeTabsContainer = findViewById(R.id.authModeTabsContainer);
        googleAuthSection = findViewById(R.id.googleAuthSection);

        tabLogin = findViewById(R.id.tabLogin);
        tabRegister = findViewById(R.id.tabRegister);
        tvError = findViewById(R.id.tvError);

        tilFullName = findViewById(R.id.tilFullName);
        tilEmail = findViewById(R.id.tilEmail);
        tilPassword = findViewById(R.id.tilPassword);
        tilConfirmPassword = findViewById(R.id.tilConfirmPassword);

        etFullName = findViewById(R.id.etFullName);
        etEmail = findViewById(R.id.etEmail);
        etPassword = findViewById(R.id.etPassword);
        etConfirmPassword = findViewById(R.id.etConfirmPassword);

        cbKeepSignedIn = findViewById(R.id.cbKeepSignedIn);
        btnSubmit = findViewById(R.id.btnSubmit);
        btnGoogleSignIn = findViewById(R.id.btnGoogleSignIn);
        switchThemeMode = findViewById(R.id.switchThemeMode);
        progressBar = findViewById(R.id.progressBar);

        int nightFlags = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        boolean currentlyNight = (nightFlags == Configuration.UI_MODE_NIGHT_YES);
        switchThemeMode.setChecked(currentlyNight);
        switchThemeMode.setText(currentlyNight ? "Night" : "Day");
    }

    private void setupListeners() {
        roleDriverTab.setOnClickListener(v -> switchPortalRole(false));
        roleAdminTab.setOnClickListener(v -> switchPortalRole(true));

        tabLogin.setOnClickListener(v -> switchMode(true));
        tabRegister.setOnClickListener(v -> switchMode(false));
        btnSubmit.setOnClickListener(v -> handleAuthSubmit());
        btnGoogleSignIn.setOnClickListener(v -> startGoogleSignIn());

        switchThemeMode.setOnCheckedChangeListener((buttonView, isNightMode) -> {
            getSharedPreferences(VehicleProfileActivity.PREFS_NAME, MODE_PRIVATE)
                    .edit()
                    .putBoolean("night_mode_enabled", isNightMode)
                    .apply();

            AppCompatDelegate.setDefaultNightMode(
                    isNightMode ? AppCompatDelegate.MODE_NIGHT_YES : AppCompatDelegate.MODE_NIGHT_NO
            );
        });
    }

    private int resolveThemeColor(int attrResId) {
        TypedValue typedValue = new TypedValue();
        getTheme().resolveAttribute(attrResId, typedValue, true);
        return typedValue.data;
    }

    private void switchPortalRole(boolean adminMode) {
        isAdminPortalMode = adminMode;
        tvError.setVisibility(View.GONE);

        int activeTextColor = resolveThemeColor(R.attr.rodvssAccentGoldText);
        int inactiveTextColor = resolveThemeColor(R.attr.rodvssTextSecondary);

        if (isAdminPortalMode) {
            roleAdminTab.setBackgroundResource(R.drawable.bg_pill_gold);
            roleAdminTab.setTextColor(activeTextColor);
            roleDriverTab.setBackground(null);
            roleDriverTab.setTextColor(inactiveTextColor);

            tvAuthSubtitle.setText("System Governance & Admin Console");
            tilEmail.setHint("Admin Email");
            authModeTabsContainer.setVisibility(View.GONE);
            tvAdminNotice.setVisibility(View.VISIBLE);
            googleAuthSection.setVisibility(View.GONE);

            switchMode(true);
            btnSubmit.setText("Access Admin Panel");
        } else {
            roleDriverTab.setBackgroundResource(R.drawable.bg_pill_gold);
            roleDriverTab.setTextColor(activeTextColor);
            roleAdminTab.setBackground(null);
            roleAdminTab.setTextColor(inactiveTextColor);

            tvAuthSubtitle.setText("Road Obstacle Detection & Vehicle Safety");
            tilEmail.setHint("Driver Email");
            authModeTabsContainer.setVisibility(View.VISIBLE);
            tvAdminNotice.setVisibility(View.GONE);
            googleAuthSection.setVisibility(View.VISIBLE);

            switchMode(true);
        }
    }

    private void switchMode(boolean loginMode) {
        isLoginMode = loginMode;
        tvError.setVisibility(View.GONE);

        int activeTabTextColor = resolveThemeColor(R.attr.rodvssAccentGoldText);
        int inactiveTabTextColor = resolveThemeColor(R.attr.rodvssTextSecondary);

        if (isLoginMode) {
            tabLogin.setBackgroundResource(R.drawable.bg_pill_gold);
            tabLogin.setTextColor(activeTabTextColor);
            tabRegister.setBackground(null);
            tabRegister.setTextColor(inactiveTabTextColor);

            tilFullName.setVisibility(View.GONE);
            tilConfirmPassword.setVisibility(View.GONE);
            btnSubmit.setText(isAdminPortalMode ? "Access Admin Panel" : "Access Dashboard");
        } else {
            tabRegister.setBackgroundResource(R.drawable.bg_pill_gold);
            tabRegister.setTextColor(activeTabTextColor);
            tabLogin.setBackground(null);
            tabLogin.setTextColor(inactiveTabTextColor);

            tilFullName.setVisibility(View.VISIBLE);
            tilConfirmPassword.setVisibility(View.VISIBLE);
            btnSubmit.setText("Send Verification & Register");
        }
    }

    private void handleAuthSubmit() {
        tvError.setVisibility(View.GONE);

        String name = etFullName.getText() != null ? etFullName.getText().toString().trim() : "";
        String email = etEmail.getText() != null ? etEmail.getText().toString().trim() : "";
        String password = etPassword.getText() != null ? etPassword.getText().toString().trim() : "";
        String confirmPass = etConfirmPassword.getText() != null ? etConfirmPassword.getText().toString().trim() : "";

        if (!isLoginMode && TextUtils.isEmpty(name)) {
            showError("Please enter your full name.");
            return;
        }
        if (TextUtils.isEmpty(email) || !Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            showError("Enter a valid email address.");
            return;
        }
        if (password.length() < 6) {
            showError("Password must be at least 6 characters.");
            return;
        }
        if (!isLoginMode && !password.equals(confirmPass)) {
            showError("Passwords do not match.");
            return;
        }

        sessionPrefs.edit().putBoolean("keep_signed_in", cbKeepSignedIn.isChecked()).apply();
        setLoading(true);

        if (isLoginMode) {
            loginUser(email, password);
        } else {
            registerDriver(name, email, password);
        }
    }

    private void loginUser(String email, String password) {
        mAuth.signInWithEmailAndPassword(email, password)
                .addOnCompleteListener(this, task -> {
                    if (task.isSuccessful() && mAuth.getCurrentUser() != null) {
                        FirebaseUser user = mAuth.getCurrentUser();
                        user.reload().addOnCompleteListener(reloadTask ->
                                routeUserByRole(user, isAdminPortalMode, false));
                    } else {
                        setLoading(false);
                        String msg = task.getException() != null
                                ? task.getException().getMessage()
                                : "Authentication failed.";
                        showError(msg);
                    }
                });
    }

    private void registerDriver(String name, String email, String password) {
        mAuth.createUserWithEmailAndPassword(email, password)
                .addOnCompleteListener(this, task -> {
                    if (task.isSuccessful() && mAuth.getCurrentUser() != null) {
                        FirebaseUser user = mAuth.getCurrentUser();
                        UserProfileChangeRequest profileUpdates = new UserProfileChangeRequest.Builder()
                                .setDisplayName(name)
                                .build();

                        user.updateProfile(profileUpdates).addOnCompleteListener(profileTask -> {
                            Map<String, Object> userDoc = new HashMap<>();
                            userDoc.put("fullName", name);
                            userDoc.put("email", email);
                            userDoc.put("role", "driver");
                            userDoc.put("status", "active");
                            userDoc.put("createdAt", FieldValue.serverTimestamp());

                            db.collection("users").document(user.getUid())
                                    .set(userDoc, SetOptions.merge())
                                    .addOnCompleteListener(dbTask -> {
                                        user.sendEmailVerification().addOnCompleteListener(verifyTask -> {
                                            setLoading(false);
                                            if (verifyTask.isSuccessful()) {
                                                showVerificationDialog(user);
                                            } else {
                                                String err = verifyTask.getException() != null
                                                        ? verifyTask.getException().getMessage()
                                                        : "Could not send verification email.";
                                                showError(err);
                                            }
                                        });
                                    });
                        });
                    } else {
                        setLoading(false);
                        String msg = task.getException() != null
                                ? task.getException().getMessage()
                                : "Registration failed.";
                        showError(msg);
                    }
                });
    }

    private void routeUserByRole(FirebaseUser user, boolean requireAdminRole, boolean isGoogleProvider) {
        db.collection("users").document(user.getUid()).get()
                .addOnSuccessListener(snapshot -> {
                    setLoading(false);

                    String role = "driver";
                    String status = "active";

                    if (snapshot.exists()) {
                        if (snapshot.getString("role") != null) {
                            role = snapshot.getString("role");
                        }
                        if (snapshot.getString("status") != null) {
                            status = snapshot.getString("status");
                        }
                    } else {
                        Map<String, Object> fallback = new HashMap<>();
                        fallback.put("fullName", !TextUtils.isEmpty(user.getDisplayName()) ? user.getDisplayName() : "Driver");
                        fallback.put("email", user.getEmail());
                        fallback.put("role", "driver");
                        fallback.put("status", "active");
                        fallback.put("createdAt", FieldValue.serverTimestamp());
                        db.collection("users").document(user.getUid()).set(fallback, SetOptions.merge());
                    }

                    if ("suspended".equalsIgnoreCase(status)) {
                        mAuth.signOut();
                        showError("This account has been suspended by an administrator.");
                        return;
                    }

                    if ("admin".equalsIgnoreCase(role)) {
                        Toast.makeText(this, "Welcome, Administrator!", Toast.LENGTH_SHORT).show();
                        navigateTo(AdminDashboardActivity.class);
                        return;
                    }

                    if (requireAdminRole) {
                        mAuth.signOut();
                        showError("Access Denied: This account does not have Admin privileges.");
                        return;
                    }

                    if (isGoogleProvider || user.isEmailVerified()) {
                        Toast.makeText(this, "Welcome back, Driver!", Toast.LENGTH_SHORT).show();
                        navigateTo(DashboardActivity.class);
                    } else {
                        showVerificationDialog(user);
                    }
                })
                .addOnFailureListener(e -> {
                    setLoading(false);
                    showError("Failed to verify account role: " + e.getMessage());
                });
    }

    private void showVerificationDialog(FirebaseUser user) {
        if (isFinishing() || isDestroyed()) return;

        new AlertDialog.Builder(this)
                .setTitle("Verify Your Driver Email")
                .setMessage("We've sent a verification link to:\n\n" + user.getEmail()
                        + "\n\nPlease open your inbox (and spam folder), click the verification link, and then tap 'I've Verified' below.")
                .setCancelable(false)
                .setPositiveButton("I've Verified", (dialog, which) -> {
                    setLoading(true);
                    user.reload().addOnCompleteListener(task -> {
                        setLoading(false);
                        if (user.isEmailVerified()) {
                            Toast.makeText(this, "Email verified! Entering RODVSS...", Toast.LENGTH_SHORT).show();
                            navigateTo(DashboardActivity.class);
                        } else {
                            Toast.makeText(this, "Email not verified yet. Please click the link in your inbox first.", Toast.LENGTH_LONG).show();
                            showVerificationDialog(user);
                        }
                    });
                })
                .setNeutralButton("Resend Email", (dialog, which) -> {
                    user.sendEmailVerification().addOnCompleteListener(task -> {
                        if (task.isSuccessful()) {
                            Toast.makeText(this, "Verification link resent to " + user.getEmail(), Toast.LENGTH_SHORT).show();
                        } else {
                            Toast.makeText(this, "Please wait a moment before resending.", Toast.LENGTH_SHORT).show();
                        }
                        showVerificationDialog(user);
                    });
                })
                .setNegativeButton("Cancel / Sign Out", (dialog, which) -> {
                    mAuth.signOut();
                    switchMode(true);
                })
                .show();
    }

    private void startGoogleSignIn() {
        tvError.setVisibility(View.GONE);
        sessionPrefs.edit().putBoolean("keep_signed_in", cbKeepSignedIn.isChecked()).apply();
        setLoading(true);

        GetSignInWithGoogleOption signInWithGoogleOption = new GetSignInWithGoogleOption.Builder(
                getString(R.string.default_web_client_id))
                .build();

        GetCredentialRequest request = new GetCredentialRequest.Builder()
                .addCredentialOption(signInWithGoogleOption)
                .build();

        credentialManager.getCredentialAsync(
                this,
                request,
                new CancellationSignal(),
                ContextCompat.getMainExecutor(this),
                new CredentialManagerCallback<GetCredentialResponse, GetCredentialException>() {
                    @Override
                    public void onResult(GetCredentialResponse result) {
                        handleGoogleCredential(result.getCredential());
                    }

                    @Override
                    public void onError(@NonNull GetCredentialException e) {
                        setLoading(false);
                        showError(e.getClass().getSimpleName() + ": " + e.getMessage());
                    }
                }
        );
    }

    private void handleGoogleCredential(Credential credential) {
        if (credential instanceof CustomCredential
                && credential.getType().equals(GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL)) {
            try {
                GoogleIdTokenCredential googleIdTokenCredential =
                        GoogleIdTokenCredential.createFrom(credential.getData());
                AuthCredential firebaseCredential =
                        GoogleAuthProvider.getCredential(googleIdTokenCredential.getIdToken(), null);

                mAuth.signInWithCredential(firebaseCredential)
                        .addOnCompleteListener(this, task -> {
                            if (task.isSuccessful() && mAuth.getCurrentUser() != null) {
                                routeUserByRole(mAuth.getCurrentUser(), false, true);
                            } else {
                                setLoading(false);
                                String msg = task.getException() != null
                                        ? task.getException().getMessage()
                                        : "Firebase Google sign-in failed.";
                                showError(msg);
                            }
                        });
            } catch (Exception e) {
                setLoading(false);
                showError("Google credential error: " + e.getMessage());
            }
        } else {
            setLoading(false);
            showError("Unexpected credential type received.");
        }
    }

    private void navigateTo(Class<?> targetActivity) {
        Intent intent = new Intent(AuthActivity.this, targetActivity);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }

    private void showError(String message) {
        tvError.setText(message);
        tvError.setVisibility(View.VISIBLE);
    }

    private void setLoading(boolean loading) {
        progressBar.setVisibility(loading ? View.VISIBLE : View.GONE);
        btnSubmit.setEnabled(!loading);
        btnGoogleSignIn.setEnabled(!loading);
        btnSubmit.setAlpha(loading ? 0.6f : 1.0f);
    }
}