package com.example.intentngingdngchphnhcameraactionimagecapture;

import android.Manifest;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ContentValues;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.provider.Settings;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.ArrayList;
import java.util.Locale;

public class MainActivity extends AppCompatActivity {

    ImageView imageView;
    Button btnCamera;
    Button btnCall;
    Button btnSms;
    EditText editPhoneNumber;

    // Launcher mới thay cho onActivityResult (chuẩn mới)
    ActivityResultLauncher<Intent> cameraLauncher;

    private String currentPhotoPath;
    private Uri currentPhotoUri;

    private static final int REQUEST_CAMERA_PERMISSION = 100;
    private static final int REQUEST_CALL_PERMISSION = 200;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        if (savedInstanceState != null) {
            currentPhotoPath = savedInstanceState.getString("currentPhotoPath");
        }

        imageView = findViewById(R.id.imageView);
        btnCamera = findViewById(R.id.btnCamera);
        btnCall = findViewById(R.id.btnCall);
        btnSms = findViewById(R.id.btnSms);
        editPhoneNumber = findViewById(R.id.editPhoneNumber);

        // If we have a saved photo path, try to display it
        if (currentPhotoPath != null) {
            File f = new File(currentPhotoPath);
            if (f.exists()) {
                setPic();
            } else {
                currentPhotoPath = null;
            }
        }

        // Khởi tạo launcher
        cameraLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    if (result.getResultCode() == RESULT_OK) {
                        // If using EXTRA_OUTPUT, the full-size image will be saved to currentPhotoPath
                        if (currentPhotoPath != null) {
                            // Debug: report whether the file exists at the expected path
                            File possible = new File(currentPhotoPath);
                            Toast.makeText(this, "Ảnh trả về: " + currentPhotoPath + " exists=" + possible.exists(), Toast.LENGTH_LONG).show();
                            setPic();
                        } else if (result.getData() != null && result.getData().getExtras() != null) {
                            // Fallback: thumbnail
                            Bitmap photo = (Bitmap) result.getData().getExtras().get("data");
                            imageView.setImageBitmap(photo);
                        }
                    } else {
                        Toast.makeText(this, "Không nhận được ảnh từ camera (không OK)", Toast.LENGTH_SHORT).show();
                    }
                }
        );

        btnCamera.setOnClickListener(v -> {
            // Diagnostic: check what camera handlers are available (helps on Android 11+ package visibility issues)
            List<String> cameraPkgs = getCameraAppPackages();
            if (cameraPkgs.isEmpty()) {
                String msg = "Không tìm thấy ứng dụng camera để xử lý hành động chụp ảnh.\n" +
                        "Hãy kiểm tra thiết bị/emulator hoặc cài app camera.\n" +
                        "Nếu dùng Android 11+, manifest cần <queries> để thấy các app.";
                new AlertDialog.Builder(this)
                        .setTitle("Ứng dụng camera không có sẵn")
                        .setMessage(msg)
                        .setPositiveButton("OK", null)
                        .show();
                return;
            } else {
                StringBuilder sb = new StringBuilder();
                sb.append("Các package tìm thấy (" + cameraPkgs.size() + "):\n\n");
                for (String p : cameraPkgs) {
                    sb.append(p).append('\n');
                }
                // Show dialog with package list (helpful for debugging on emulator/device)
                new AlertDialog.Builder(this)
                        .setTitle("Ứng dụng camera tìm thấy")
                        .setMessage(sb.toString())
                        .setPositiveButton("OK", null)
                        .show();
            }

            if (checkCameraPermission()) {
                try {
                    dispatchTakePictureIntent();
                } catch (IOException e) {
                    Toast.makeText(this, "Không thể tạo file ảnh: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                }
            } else {
                // If user denied with "Don't ask again" we should show a dialog directing them to settings
                if (!ActivityCompat.shouldShowRequestPermissionRationale(this, Manifest.permission.CAMERA)
                        && ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_DENIED) {
                    showPermissionDeniedPermanentlyDialog();
                } else {
                    Toast.makeText(this, "Yêu cầu quyền camera", Toast.LENGTH_SHORT).show();
                    requestCameraPermission();
                }
            }
        });

        btnCall.setOnClickListener(v -> onCallClicked());
        btnSms.setOnClickListener(v -> onSmsClicked());
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putString("currentPhotoPath", currentPhotoPath);
    }

    // Mở camera with full-size photo
    private void dispatchTakePictureIntent() throws IOException {
        Intent takePictureIntent = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
        // Ensure there's a camera activity to handle the intent
        if (takePictureIntent.resolveActivity(getPackageManager()) != null) {
            Uri photoURI = null;

            // Prefer MediaStore URI on Android Q+ (more reliable on modern devices/emulators)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                photoURI = createImageUriMediaStore();
                if (photoURI != null) {
                    currentPhotoPath = null; // we're using URI instead of file path
                }
            }

            // Fallback to FileProvider if MediaStore creation failed or on older devices
            if (photoURI == null) {
                File photoFile = createImageFile();
                if (photoFile != null) {
                    // Debug: show where we are saving the photo (helps verify path/permissions)
                    Toast.makeText(this, "Ảnh sẽ lưu ở: " + photoFile.getAbsolutePath(), Toast.LENGTH_LONG).show();
                    photoURI = FileProvider.getUriForFile(this,
                            getPackageName() + ".fileprovider",
                            photoFile);
                }
            } else {
                // Debug: show MediaStore uri
                Toast.makeText(this, "Ảnh sẽ lưu ở (MediaStore URI): " + photoURI, Toast.LENGTH_LONG).show();
            }

            if (photoURI != null) {
                takePictureIntent.putExtra(MediaStore.EXTRA_OUTPUT, photoURI);
                // Grant temporary read/write permission to camera app
                takePictureIntent.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);

                // Additionally grant permission to all camera activities that can handle the intent
                List<ResolveInfo> resInfoList = getPackageManager().queryIntentActivities(takePictureIntent, PackageManager.MATCH_DEFAULT_ONLY);
                for (ResolveInfo resolveInfo : resInfoList) {
                    String packageName = resolveInfo.activityInfo.packageName;
                    grantUriPermission(packageName, photoURI, Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
                }

                // Some devices need ClipData set
                try {
                    ClipData clip = ClipData.newUri(getContentResolver(), "image", photoURI);
                    takePictureIntent.setClipData(clip);
                } catch (Exception ignored) {
                }

                Toast.makeText(this, "Mở camera...", Toast.LENGTH_SHORT).show();
                cameraLauncher.launch(takePictureIntent);
            } else {
                Toast.makeText(this, "Không tạo được Uri hoặc file ảnh", Toast.LENGTH_SHORT).show();
            }
        } else {
            Toast.makeText(this, "Không tìm thấy ứng dụng camera trên thiết bị", Toast.LENGTH_LONG).show();
        }
    }

    // Create a MediaStore URI for the new image (works well on Android Q+ without FileProvider)
    private Uri createImageUriMediaStore() {
        try {
            String timeStamp = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(new Date());
            String displayName = "IMG_" + timeStamp + ".jpg";
            ContentValues values = new ContentValues();
            values.put(MediaStore.Images.Media.DISPLAY_NAME, displayName);
            values.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
            values.put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/MyApp");
            Uri uri = getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
            currentPhotoUri = uri;
            return uri;
        } catch (Exception e) {
            e.printStackTrace();
            return null;
        }
    }

    private File createImageFile() throws IOException {
        // Create an image file name
        String timeStamp = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(new Date());
        String imageFileName = "JPEG_" + timeStamp + "_";
        File storageDir = getExternalFilesDir(Environment.DIRECTORY_PICTURES);
        if (storageDir == null) {
            storageDir = getFilesDir();
        }
        File image = File.createTempFile(
                imageFileName,  /* prefix */
                ".jpg",         /* suffix */
                storageDir      /* directory */
        );

        // Save a file: path for use with ACTION_VIEW intents
        currentPhotoPath = image.getAbsolutePath();
        return image;
    }

    // Set scaled pic to imageView to avoid OOM
    private void setPic() {
        if (currentPhotoUri != null) {
            // Load image from URI (MediaStore path)
            try {
                imageView.setImageURI(currentPhotoUri);
                return;
            } catch (Exception ignored) {
            }
        }
        // Get the dimensions of the View
        int targetW = imageView.getWidth();
        int targetH = imageView.getHeight();

        if (targetW == 0 || targetH == 0) {
            // View hasn't been laid out yet. Use a reasonable default and reload later
            targetW = 800;
            targetH = 600;
        }

        // Get the dimensions of the bitmap
        BitmapFactory.Options bmOptions = new BitmapFactory.Options();
        bmOptions.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(currentPhotoPath, bmOptions);
        int photoW = bmOptions.outWidth;
        int photoH = bmOptions.outHeight;

        // Determine how much to scale down the image
        int scaleFactor = Math.max(1, Math.min(photoW/targetW, photoH/targetH));

        // Decode the image file into a Bitmap sized to fill the View
        bmOptions.inJustDecodeBounds = false;
        bmOptions.inSampleSize = scaleFactor;
        bmOptions.inPurgeable = true;

        Bitmap bitmap = BitmapFactory.decodeFile(currentPhotoPath, bmOptions);
        if (bitmap != null) {
            imageView.setImageBitmap(bitmap);
        } else {
            Toast.makeText(this, "Không thể đọc ảnh đã chụp", Toast.LENGTH_SHORT).show();
        }
    }

    // Kiểm tra quyền
    private boolean checkCameraPermission() {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
                == PackageManager.PERMISSION_GRANTED;
    }

    // Xin quyền (sử dụng API cũ vì đơn giản trong ví dụ này)
    private void requestCameraPermission() {
        ActivityCompat.requestPermissions(this,
                new String[]{Manifest.permission.CAMERA}, REQUEST_CAMERA_PERMISSION);
    }

    // Kết quả xin quyền
    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        if (requestCode == REQUEST_CAMERA_PERMISSION) {
            if (grantResults.length > 0 &&
                    grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                try {
                    dispatchTakePictureIntent();
                } catch (IOException e) {
                    Toast.makeText(this, "Không thể tạo file ảnh: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                }
            } else {
                // If user denied and we should not show rationale anymore, they chose "Don't ask again"
                if (!ActivityCompat.shouldShowRequestPermissionRationale(this, Manifest.permission.CAMERA)) {
                    showPermissionDeniedPermanentlyDialog();
                } else {
                    Toast.makeText(this, "Không có quyền camera!", Toast.LENGTH_SHORT).show();
                }
            }
        } else if (requestCode == REQUEST_CALL_PERMISSION) {
            if (grantResults.length > 0 &&
                    grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                // Permission granted, you can place the call now
                onCallClicked();
            } else {
                Toast.makeText(this, "Quyền gọi điện bị từ chối", Toast.LENGTH_SHORT).show();
            }
        }
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
    }

    private void showPermissionDeniedPermanentlyDialog() {
        new AlertDialog.Builder(this)
                .setTitle("Quyền camera bị từ chối")
                .setMessage("Bạn đã từ chối quyền camera và không muốn được hỏi lại. Vui lòng cấp quyền trong Cài đặt ứng dụng để sử dụng chức năng chụp ảnh.")
                .setPositiveButton("Mở cài đặt", (dialog, which) -> openAppSettings())
                .setNegativeButton("Hủy", null)
                .show();
    }

    private void openAppSettings() {
        try {
            Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", getPackageName(), null));
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(intent);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, "Không thể mở cài đặt ứng dụng", Toast.LENGTH_SHORT).show();
        }
    }

    // New call/sms methods
    private void onCallClicked() {
        String number = editPhoneNumber.getText().toString().trim();
        if (number.isEmpty()) {
            Toast.makeText(this, "Vui lòng nhập số điện thoại", Toast.LENGTH_SHORT).show();
            return;
        }

        // Check telephony feature
        if (!getPackageManager().hasSystemFeature(PackageManager.FEATURE_TELEPHONY)) {
            Toast.makeText(this, "Thiết bị không hỗ trợ gọi điện", Toast.LENGTH_SHORT).show();
            return;
        }

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED) {
            Intent callIntent = new Intent(Intent.ACTION_CALL, Uri.parse("tel:" + number));
            try {
                startActivity(callIntent);
            } catch (ActivityNotFoundException e) {
                Toast.makeText(this, "Không thể thực hiện cuộc gọi", Toast.LENGTH_SHORT).show();
            }
        } else {
            // Request permission
            ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.CALL_PHONE}, REQUEST_CALL_PERMISSION);
        }
    }

    private void onSmsClicked() {
        String number = editPhoneNumber.getText().toString().trim();
        if (number.isEmpty()) {
            Toast.makeText(this, "Vui lòng nhập số điện thoại", Toast.LENGTH_SHORT).show();
            return;
        }

        Uri uri = Uri.parse("smsto:" + number);
        Intent smsIntent = new Intent(Intent.ACTION_SENDTO, uri);
        smsIntent.putExtra("sms_body", "Xin chào!");
        if (smsIntent.resolveActivity(getPackageManager()) != null) {
            startActivity(smsIntent);
        } else {
            Toast.makeText(this, "Không tìm thấy ứng dụng SMS", Toast.LENGTH_SHORT).show();
        }
    }

    // Diagnostic helper: return list of package names that can handle ACTION_IMAGE_CAPTURE
    private List<String> getCameraAppPackages() {
        Intent intent = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
        List<ResolveInfo> res = getPackageManager().queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY);
        List<String> pkgs = new ArrayList<>();
        if (res != null) {
            for (ResolveInfo ri : res) {
                if (ri != null && ri.activityInfo != null && ri.activityInfo.packageName != null) {
                    pkgs.add(ri.activityInfo.packageName);
                }
            }
        }
        return pkgs;
    }

}