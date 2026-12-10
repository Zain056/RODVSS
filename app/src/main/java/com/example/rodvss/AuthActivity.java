package com.example.rodvss;

import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.text.TextUtils;
import android.util.Patterns;
import android.view.View;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.AppCompatButton;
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

public class AuthActivity extends AppCompatActivity {

    private FirebaseAuth mAuth;
    private CredentialManager credentialManager;
    private SharedPreferences sessionPrefs;

    private TextView tabLogin, tabRegister, tvError;
    private TextInputLayout tilFullName, tilConfirmPassword;
    private TextInputEditText etFullName, etEmail, etPassword, etConfirmPassword;
    private CheckBox cbKeepSignedIn;
    private AppCompatButton btnSubmit;
    private LinearLayout btnGoogleSignIn;
    private ProgressBar progressBar;

    private boolean isLoginMode = true;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_auth);

        mAuth = FirebaseAuth.getInstance();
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
            if (keepSignedIn) {
                navigateToVehicleSetup();
            } else {
                mAuth.signOut();
            }
        }
    }

    private void initViews() {
        tabLogin = findViewById(R.id.tabLogin);
        tabRegister = findViewById(R.id.tabRegister);
        tvError = findViewById(R.id.tvError);

        tilFullName = findViewById(R.id.tilFullName);
        tilConfirmPassword = findViewById(R.id.tilConfirmPassword);

        etFullName = findViewById(R.id.etFullName);
        etEmail = findViewById(R.id.etEmail);
        etPassword = findViewById(R.id.etPassword);
        etConfirmPassword = findViewById(R.id.etConfirmPassword);

        cbKeepSignedIn = findViewById(R.id.cbKeepSignedIn);
        btnSubmit = findViewById(R.id.btnSubmit);
        btnGoogleSignIn = findViewById(R.id.btnGoogleSignIn);
        progressBar = findViewById(R.id.progressBar);
    }

    private void setupListeners() {
        tabLogin.setOnClickListener(v -> switchMode(true));
        tabRegister.setOnClickListener(v -> switchMode(false));
        btnSubmit.setOnClickListener(v -> handleAuthSubmit());
        btnGoogleSignIn.setOnClickListener(v -> startGoogleSignIn());
    }

    private void switchMode(boolean loginMode) {
        isLoginMode = loginMode;
        tvError.setVisibility(View.GONE);

        if (isLoginMode) {
            tabLogin.setBackgroundResource(R.drawable.bg_gold_button);
            tabLogin.setTextColor(ContextCompat.getColor(this, R.color.espresso_bg));
            tabRegister.setBackground(null);
            tabRegister.setTextColor(ContextCompat.getColor(this, R.color.sand_muted));

            tilFullName.setVisibility(View.GONE);
            tilConfirmPassword.setVisibility(View.GONE);
            btnSubmit.setText("ACCESS DASHBOARD");
        } else {
            tabRegister.setBackgroundResource(R.drawable.bg_gold_button);
            tabRegister.setTextColor(ContextCompat.getColor(this, R.color.espresso_bg));
            tabLogin.setBackground(null);
            tabLogin.setTextColor(ContextCompat.getColor(this, R.color.sand_muted));

            tilFullName.setVisibility(View.VISIBLE);
            tilConfirmPassword.setVisibility(View.VISIBLE);
            btnSubmit.setText("CREATE DRIVER ACCOUNT");
        }
    }

    // --- 1. EMAIL & PASSWORD AUTH ---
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
            showError("Enter a valid driver email address.");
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

        saveSessionPreference();
        setLoading(true);

        if (isLoginMode) {
            loginDriver(email, password);
        } else {
            registerDriver(name, email, password);
        }
    }

    private void loginDriver(String email, String password) {
        mAuth.signInWithEmailAndPassword(email, password)
                .addOnCompleteListener(this, task -> {
                    setLoading(false);
                    if (task.isSuccessful()) {
                        Toast.makeText(this, "Welcome back, Driver!", Toast.LENGTH_SHORT).show();
                        navigateToVehicleSetup();
                    } else {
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
                    if (task.isSuccessful()) {
                        FirebaseUser user = mAuth.getCurrentUser();
                        if (user != null) {
                            UserProfileChangeRequest profileUpdates = new UserProfileChangeRequest.Builder()
                                    .setDisplayName(name)
                                    .build();
                            user.updateProfile(profileUpdates).addOnCompleteListener(profileTask -> {
                                setLoading(false);
                                Toast.makeText(this, "Driver account created!", Toast.LENGTH_SHORT).show();
                                navigateToVehicleSetup();
                            });
                        } else {
                            setLoading(false);
                            navigateToVehicleSetup();
                        }
                    } else {
                        setLoading(false);
                        String msg = task.getException() != null
                                ? task.getException().getMessage()
                                : "Registration failed.";
                        showError(msg);
                    }
                });
    }

    // --- 2. GOOGLE SIGN-IN ---
    private void startGoogleSignIn() {
        tvError.setVisibility(View.GONE);
        saveSessionPreference();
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
            GoogleIdTokenCredential googleIdTokenCredential =
                    GoogleIdTokenCredential.createFrom(credential.getData());
            AuthCredential firebaseCredential =
                    GoogleAuthProvider.getCredential(googleIdTokenCredential.getIdToken(), null);

            mAuth.signInWithCredential(firebaseCredential)
                    .addOnCompleteListener(this, task -> {
                        setLoading(false);
                        if (task.isSuccessful()) {
                            Toast.makeText(this, "Signed in with Google!", Toast.LENGTH_SHORT).show();
                            navigateToVehicleSetup();
                        } else {
                            String msg = task.getException() != null
                                    ? task.getException().getMessage()
                                    : "Firebase Google authentication failed.";
                            showError(msg);
                        }
                    });
        } else {
            setLoading(false);
            showError("Unsupported credential type returned.");
        }
    }

    // --- HELPERS ---
    private void saveSessionPreference() {
        sessionPrefs.edit().putBoolean("keep_signed_in", cbKeepSignedIn.isChecked()).apply();
    }

    private void navigateToVehicleSetup() {
        Intent intent = new Intent(AuthActivity.this, VehicleProfileActivity.class);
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
        float alpha = loading ? 0.6f : 1.0f;
        btnSubmit.setAlpha(alpha);
        btnGoogleSignIn.setAlpha(alpha);
    }
}