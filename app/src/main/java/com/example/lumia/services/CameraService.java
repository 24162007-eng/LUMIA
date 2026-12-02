package com.example.lumia.services;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Matrix;
import android.graphics.Rect;
import android.graphics.RectF;
import android.media.Image;
import android.os.SystemClock;
import android.util.Log;

import androidx.camera.core.CameraSelector;
import androidx.camera.core.ExperimentalGetImage;
import androidx.camera.core.ImageAnalysis;
import androidx.camera.core.ImageProxy;
import androidx.camera.core.Preview;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.LifecycleOwner;

import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.common.util.concurrent.ListenableFuture;

// MediaPipe (ALERT)
import com.google.mediapipe.framework.image.BitmapImageBuilder;
import com.google.mediapipe.framework.image.MPImage;
import com.google.mediapipe.tasks.components.containers.Category;
import com.google.mediapipe.tasks.components.containers.Detection;
import com.google.mediapipe.tasks.core.BaseOptions;
import com.google.mediapipe.tasks.vision.core.RunningMode;
import com.google.mediapipe.tasks.vision.objectdetector.ObjectDetector;
import com.google.mediapipe.tasks.vision.objectdetector.ObjectDetectorResult;

// ML Kit (SEE)
import com.google.mlkit.vision.common.InputImage;

// Image Labeling
import com.google.mlkit.vision.label.ImageLabel;
import com.google.mlkit.vision.label.ImageLabeling;
import com.google.mlkit.vision.label.ImageLabeler;
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions;

// Object Detection (ML Kit)
import com.google.mlkit.vision.objects.DetectedObject;
import com.google.mlkit.vision.objects.ObjectDetection;
import com.google.mlkit.vision.objects.defaults.ObjectDetectorOptions;

// OCR
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

@SuppressLint("UnsafeOptInUsageError")
@ExperimentalGetImage
public class CameraService {

    private static final String BENCHMARK_TAG = "LUMIA_BENCHMARK";

    // Interval giữa các lần phân tích (SEE)
    private static final long DETECTION_INTERVAL = 500;

    // Interval giữa các lần phân tích (ALERT)
    private static final long ALERT_INTERVAL = 300;

    // Model EfficientDet-Lite0 đặt trong app/src/main/assets/
    private static final String ALERT_MODEL_ASSET = "efficientdet_lite0.tflite";
    private static final float ALERT_SCORE_THRESHOLD = 0.4f;
    private static final int ALERT_MAX_RESULTS = 10;

    private final Context context;
    private final ExecutorService cameraExecutor;

    // Các model AI (SEE)
    private final ImageLabeler imageLabeler;
    private final com.google.mlkit.vision.objects.ObjectDetector objectDetector;
    private final TextRecognizer textRecognizer;

    // Model AI (ALERT) - tạo khi dùng lần đầu, chỉ truy cập trên cameraExecutor
    private ObjectDetector alertDetector;

    // Chống xử lý nhiều frame cùng lúc
    private final AtomicBoolean isProcessing =
            new AtomicBoolean(false);

    private ProcessCameraProvider cameraProvider;
    private ImageAnalysis imageAnalysis;
    private Preview preview;

    // Listener SEE
    private OnDetectionResultsListener listener;

    // Listener ALERT
    private OnAlertDetectionListener alertListener;

    // Chế độ camera hiện tại
    private CameraMode cameraMode = CameraMode.NONE;

    private long lastDetectionTime = 0;
    private String lastResult = "";

    private boolean released = false;

    private enum CameraMode {
        NONE,
        SEE,
        ALERT
    }

    // =========================================
    // INTERFACE SEE
    // =========================================

    public interface OnDetectionResultsListener {

        void onDetectionResults(
                List<String> labels,
                List<String> objects,
                String recognizedText,
                long inferenceTimeMs
        );

        void onError(String error);
    }

    // =========================================
    // INTERFACE ALERT
    // =========================================

    public interface OnAlertDetectionListener {

        void onAlertObjectsDetected(
                List<AlertObjectInfo> objects,
                long inferenceTimeMs
        );

        void onError(String error);
    }

    // =========================================
    // CONSTRUCTOR
    // =========================================

    public CameraService(Context context) {

        this.context = context.getApplicationContext();

        cameraExecutor = Executors.newSingleThreadExecutor();

        // Image Labeling
        imageLabeler = ImageLabeling.getClient(
                ImageLabelerOptions.DEFAULT_OPTIONS
        );

        // Object Detection (ML Kit, dùng cho SEE)
        ObjectDetectorOptions options =
                new ObjectDetectorOptions.Builder()
                        .setDetectorMode(
                                ObjectDetectorOptions.STREAM_MODE
                        )
                        .enableClassification()
                        .build();

        objectDetector = ObjectDetection.getClient(options);

        // OCR
        textRecognizer = TextRecognition.getClient(
                TextRecognizerOptions.DEFAULT_OPTIONS
        );
    }

    // =========================================
    // START CAMERA - SEE
    // =========================================

    public void startCamera(
            LifecycleOwner lifecycleOwner,
            PreviewView previewView,
            OnDetectionResultsListener listener
    ) {

        if (released) {
            return;
        }

        this.listener = listener;
        this.alertListener = null;
        this.cameraMode = CameraMode.SEE;

        lastResult = "";
        lastDetectionTime = 0;

        bindCamera(
                lifecycleOwner,
                previewView
        );
    }

    // =========================================
    // START CAMERA - ALERT
    // =========================================

    public void startAlertCamera(
            LifecycleOwner lifecycleOwner,
            PreviewView previewView,
            OnAlertDetectionListener alertListener
    ) {

        if (released) {
            return;
        }

        this.listener = null;
        this.alertListener = alertListener;
        this.cameraMode = CameraMode.ALERT;

        lastResult = "";
        lastDetectionTime = 0;

        bindCamera(
                lifecycleOwner,
                previewView
        );
    }

    // =========================================
    // BIND CAMERA
    // =========================================

    private void bindCamera(
            LifecycleOwner lifecycleOwner,
            PreviewView previewView
    ) {

        ListenableFuture<ProcessCameraProvider> future =
                ProcessCameraProvider.getInstance(context);

        future.addListener(() -> {

            if (released) {
                return;
            }

            try {

                cameraProvider = future.get();

                // Preview
                preview = new Preview.Builder().build();

                preview.setSurfaceProvider(
                        previewView.getSurfaceProvider()
                );

                // Image Analysis
                imageAnalysis =
                        new ImageAnalysis.Builder()
                                .setBackpressureStrategy(
                                        ImageAnalysis
                                                .STRATEGY_KEEP_ONLY_LATEST
                                )
                                .build();

                imageAnalysis.setAnalyzer(
                        cameraExecutor,
                        this::analyzeImage
                );

                CameraSelector selector =
                        CameraSelector.DEFAULT_BACK_CAMERA;

                cameraProvider.unbindAll();

                cameraProvider.bindToLifecycle(
                        lifecycleOwner,
                        selector,
                        preview,
                        imageAnalysis
                );

            } catch (ExecutionException | InterruptedException e) {

                if (e instanceof InterruptedException) {
                    Thread.currentThread().interrupt();
                }

                notifyError(
                        "Không thể khởi động camera: "
                                + e.getMessage()
                );

                notifyAlertError(
                        "Không thể khởi động camera: "
                                + e.getMessage()
                );

            } catch (Exception e) {

                notifyError(
                        "Lỗi camera: " + e.getMessage()
                );

                notifyAlertError(
                        "Lỗi camera: " + e.getMessage()
                );
            }

        }, ContextCompat.getMainExecutor(context));
    }

    // =========================================
    // ANALYZE IMAGE
    // =========================================

    private void analyzeImage(ImageProxy imageProxy) {

        if (released ||
                !isProcessing.compareAndSet(false, true)) {

            imageProxy.close();
            return;
        }

        long currentTime = SystemClock.elapsedRealtime();

        long interval = cameraMode == CameraMode.ALERT
                ? ALERT_INTERVAL
                : DETECTION_INTERVAL;

        // Giới hạn tần suất xử lý
        if (currentTime - lastDetectionTime < interval) {

            imageProxy.close();
            isProcessing.set(false);
            return;
        }

        Image mediaImage = imageProxy.getImage();

        if (mediaImage == null) {

            imageProxy.close();
            isProcessing.set(false);
            return;
        }

        lastDetectionTime = currentTime;

        long startTimeMs = SystemClock.elapsedRealtime();

        // =================================
        // ALERT: MEDIAPIPE EFFICIENTDET
        // (tự đóng imageProxy và reset isProcessing)
        // =================================

        if (cameraMode == CameraMode.ALERT) {

            analyzeAlert(
                    imageProxy,
                    startTimeMs
            );

            return;
        }

        try {

            InputImage inputImage =
                    InputImage.fromMediaImage(
                            mediaImage,
                            imageProxy.getImageInfo()
                                    .getRotationDegrees()
                    );

            // =================================
            // SEE: 3 MODEL
            // =================================

            if (cameraMode == CameraMode.SEE) {

                analyzeSee(
                        inputImage,
                        imageProxy,
                        startTimeMs
                );

                return;
            }

            // Không có mode
            imageProxy.close();
            isProcessing.set(false);

        } catch (Exception e) {

            imageProxy.close();
            isProcessing.set(false);

            notifyError(
                    "Không thể phân tích hình ảnh: "
                            + e.getMessage()
            );
        }
    }

    // =========================================
    // ALERT DETECTOR (MEDIAPIPE)
    // =========================================

    private ObjectDetector getAlertDetector() {

        if (alertDetector == null) {

            BaseOptions baseOptions =
                    BaseOptions.builder()
                            .setModelAssetPath(ALERT_MODEL_ASSET)
                            .build();

            ObjectDetector.ObjectDetectorOptions options =
                    ObjectDetector.ObjectDetectorOptions.builder()
                            .setBaseOptions(baseOptions)
                            .setRunningMode(RunningMode.IMAGE)
                            .setScoreThreshold(ALERT_SCORE_THRESHOLD)
                            .setMaxResults(ALERT_MAX_RESULTS)
                            .build();

            alertDetector =
                    ObjectDetector.createFromOptions(context, options);
        }

        return alertDetector;
    }

    private void closeAlertDetector() {

        if (alertDetector != null) {
            alertDetector.close();
            alertDetector = null;
        }
    }

    // =========================================
    // ANALYZE ALERT
    // Chạy đồng bộ trên cameraExecutor
    // =========================================

    private void analyzeAlert(
            ImageProxy imageProxy,
            long startTimeMs
    ) {

        Bitmap bitmap = null;
        MPImage mpImage = null;

        try {

            ObjectDetector detector = getAlertDetector();

            // Xoay ảnh thẳng đứng để tọa độ trái/phải khớp với người dùng
            int rotation = imageProxy.getImageInfo().getRotationDegrees();

            bitmap = imageProxy.toBitmap();

            if (rotation != 0) {

                Matrix matrix = new Matrix();
                matrix.postRotate(rotation);

                Bitmap rotated = Bitmap.createBitmap(
                        bitmap,
                        0,
                        0,
                        bitmap.getWidth(),
                        bitmap.getHeight(),
                        matrix,
                        true
                );

                bitmap.recycle();
                bitmap = rotated;
            }

            int frameWidth = bitmap.getWidth();
            int frameHeight = bitmap.getHeight();

            mpImage = new BitmapImageBuilder(bitmap).build();

            ObjectDetectorResult result = detector.detect(mpImage);

            long inferenceTimeMs =
                    SystemClock.elapsedRealtime() - startTimeMs;

            if (released) {
                return;
            }

            List<AlertObjectInfo> alertResults = new ArrayList<>();

            for (Detection detection : result.detections()) {

                if (detection.categories().isEmpty()) {
                    continue;
                }

                Category category = detection.categories().get(0);

                RectF boxF = detection.boundingBox();

                Rect box = new Rect(
                        Math.round(boxF.left),
                        Math.round(boxF.top),
                        Math.round(boxF.right),
                        Math.round(boxF.bottom)
                );

                String label = category.categoryName();
                float score = category.score();

                Log.d(
                        "LUMIA_OBJECT_DEBUG",
                        "box=" + box
                                + " label=" + label
                                + " score=" + score
                );

                alertResults.add(
                        new AlertObjectInfo(
                                box,
                                label,
                                score,
                                frameWidth,
                                frameHeight
                        )
                );
            }

            Log.d(
                    "LUMIA_OBJECT_DEBUG",
                    "frame " + frameWidth + "x" + frameHeight
                            + " rot=" + rotation
                            + " count=" + alertResults.size()
                            + " time=" + inferenceTimeMs + "ms"
            );

            OnAlertDetectionListener currentListener = alertListener;

            if (currentListener != null
                    && cameraMode == CameraMode.ALERT) {

                currentListener.onAlertObjectsDetected(
                        alertResults,
                        inferenceTimeMs
                );
            }

        } catch (Exception e) {

            Log.e("LUMIA_OBJECT_DEBUG", "Lỗi ALERT", e);

            notifyAlertError(
                    "Lỗi ALERT: " + e.getMessage()
            );

        } finally {

            if (mpImage != null) {
                mpImage.close();
            }

            if (bitmap != null && !bitmap.isRecycled()) {
                bitmap.recycle();
            }

            imageProxy.close();
            isProcessing.set(false);
        }
    }

    // =========================================
    // ANALYZE SEE
    // 3 MODEL
    // =========================================

    private void analyzeSee(
            InputImage inputImage,
            ImageProxy imageProxy,
            long startTimeMs
    ) {

        // Model 1: Image Labeling
        Task<List<ImageLabel>> labelingTask =
                imageLabeler.process(inputImage);

        // Model 2: Object Detection
        Task<List<DetectedObject>> detectionTask =
                objectDetector.process(inputImage);

        // Model 3: OCR
        Task<Text> textTask =
                textRecognizer.process(inputImage);

        Tasks.whenAllComplete(
                labelingTask,
                detectionTask,
                textTask
        ).addOnCompleteListener(task -> {

            long inferenceTimeMs =
                    SystemClock.elapsedRealtime() - startTimeMs;

            Log.d(
                    BENCHMARK_TAG,
                    "SEE Inference Latency: "
                            + inferenceTimeMs + " ms"
            );

            try {

                if (released) {
                    return;
                }

                // =================================
                // IMAGE LABELING
                // =================================

                List<String> labelResults =
                        new ArrayList<>();

                if (labelingTask.isSuccessful()) {

                    List<ImageLabel> labels =
                            labelingTask.getResult();

                    if (labels != null) {

                        for (ImageLabel label : labels) {

                            if (label.getConfidence()
                                    >= 0.60f) {

                                labelResults.add(
                                        label.getText()
                                                + " - "
                                                + Math.round(
                                                label.getConfidence()
                                                        * 100
                                        ) + "%"
                                );
                            }

                            if (labelResults.size() >= 3) {
                                break;
                            }
                        }
                    }
                }

                // =================================
                // OBJECT DETECTION
                // =================================

                List<String> objectResults =
                        new ArrayList<>();

                if (detectionTask.isSuccessful()) {

                    List<DetectedObject> detectedObjects =
                            detectionTask.getResult();

                    if (detectedObjects != null) {

                        for (DetectedObject object
                                : detectedObjects) {

                            Rect box =
                                    object.getBoundingBox();

                            String objectName =
                                    "Chưa phân loại";

                            String confidenceText = "";

                            if (!object.getLabels().isEmpty()) {

                                DetectedObject.Label label =
                                        object.getLabels().get(0);

                                objectName =
                                        label.getText();

                                float confidence =
                                        label.getConfidence();

                                confidenceText =
                                        " - "
                                                + Math.round(
                                                confidence * 100
                                        ) + "%";
                            }

                            String result =
                                    objectName
                                            + confidenceText
                                            + " | Vị trí: ("
                                            + box.left + ", "
                                            + box.top + ") - ("
                                            + box.right + ", "
                                            + box.bottom + ")";

                            objectResults.add(result);
                        }
                    }
                }

                // =================================
                // OCR
                // =================================

                String recognizedText = "";

                if (textTask.isSuccessful()) {

                    Text textResult =
                            textTask.getResult();

                    if (textResult != null) {

                        recognizedText =
                                textResult.getText().trim();
                    }
                }

                // =================================
                // KIỂM TRA LỖI
                // =================================

                if (!labelingTask.isSuccessful()) {

                    notifyError(
                            "Image Labeling lỗi: "
                                    + labelingTask.getException()
                    );

                    return;
                }

                if (!detectionTask.isSuccessful()) {

                    notifyError(
                            "Object Detection lỗi: "
                                    + detectionTask.getException()
                    );

                    return;
                }

                if (!textTask.isSuccessful()) {

                    notifyError(
                            "Text Recognition lỗi: "
                                    + textTask.getException()
                    );

                    return;
                }

                // =================================
                // CALLBACK SEE
                // =================================

                String currentResult =
                        labelResults.toString()
                                + objectResults.toString()
                                + recognizedText;

                // Chỉ callback khi kết quả thay đổi
                if (!currentResult.equals(lastResult)) {

                    lastResult = currentResult;

                    if (listener != null
                            && cameraMode == CameraMode.SEE) {

                        listener.onDetectionResults(
                                new ArrayList<>(labelResults),
                                new ArrayList<>(objectResults),
                                recognizedText,
                                inferenceTimeMs
                        );
                    }
                }

            } catch (Exception e) {

                notifyError(
                        "Lỗi xử lý kết quả nhận diện: "
                                + e.getMessage()
                );

            } finally {

                imageProxy.close();
                isProcessing.set(false);
            }
        });
    }

    // =========================================
    // NOTIFY ERROR - SEE
    // =========================================

    private void notifyError(String error) {

        if (listener != null
                && !released
                && cameraMode == CameraMode.SEE) {

            listener.onError(error);
        }
    }

    // =========================================
    // NOTIFY ERROR - ALERT
    // =========================================

    private void notifyAlertError(String error) {

        OnAlertDetectionListener currentListener = alertListener;

        if (currentListener != null
                && !released
                && cameraMode == CameraMode.ALERT) {

            currentListener.onError(error);
        }
    }

    // =========================================
    // STOP CAMERA
    // =========================================

    public void stopCamera() {

        if (imageAnalysis != null) {

            imageAnalysis.clearAnalyzer();
            imageAnalysis = null;
        }

        if (cameraProvider != null) {

            cameraProvider.unbindAll();
            cameraProvider = null;
        }

        preview = null;

        listener = null;
        alertListener = null;

        cameraMode = CameraMode.NONE;

        lastResult = "";
        lastDetectionTime = 0;
    }

    // =========================================
    // RELEASE RESOURCES
    // =========================================

    public void release() {

        if (released) {
            return;
        }

        released = true;

        stopCamera();

        imageLabeler.close();
        objectDetector.close();
        textRecognizer.close();

        // Đóng detector MediaPipe trên đúng luồng đang dùng nó,
        // sau khi các frame đang xử lý (nếu có) chạy xong
        cameraExecutor.execute(this::closeAlertDetector);
        cameraExecutor.shutdown();
    }
}