package com.example.lumia.services;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Rect;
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

import com.google.mlkit.vision.common.InputImage;

// Image Labeling
import com.google.mlkit.vision.label.ImageLabel;
import com.google.mlkit.vision.label.ImageLabeling;
import com.google.mlkit.vision.label.ImageLabeler;
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions;

// Object Detection
import com.google.mlkit.vision.objects.DetectedObject;
import com.google.mlkit.vision.objects.ObjectDetection;
import com.google.mlkit.vision.objects.ObjectDetector;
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

    // Interval giữa các lần phân tích
    private static final long DETECTION_INTERVAL = 500;

    private final Context context;
    private final ExecutorService cameraExecutor;

    // Các model AI
    private final ImageLabeler imageLabeler;
    private final ObjectDetector objectDetector;
    private final TextRecognizer textRecognizer;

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

        // Object Detection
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

        // Giới hạn tần suất xử lý
        if (currentTime - lastDetectionTime
                < DETECTION_INTERVAL) {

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

        try {

            InputImage inputImage =
                    InputImage.fromMediaImage(
                            mediaImage,
                            imageProxy.getImageInfo()
                                    .getRotationDegrees()
                    );

            // =================================
            // ALERT: CHỈ OBJECT DETECTION
            // =================================

            if (cameraMode == CameraMode.ALERT) {

                analyzeAlert(
                        inputImage,
                        imageProxy,
                        startTimeMs
                );

                return;
            }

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

            notifyAlertError(
                    "Không thể phân tích hình ảnh: "
                            + e.getMessage()
            );
        }
    }

    // =========================================
    // ANALYZE ALERT
    // CHỈ OBJECT DETECTION
    // =========================================

    private void analyzeAlert(
            InputImage inputImage,
            ImageProxy imageProxy,
            long startTimeMs
    ) {

        Task<List<DetectedObject>> detectionTask =
                objectDetector.process(inputImage);

        detectionTask.addOnCompleteListener(task -> {

            long inferenceTimeMs =
                    SystemClock.elapsedRealtime() - startTimeMs;

            Log.d(
                    BENCHMARK_TAG,
                    "ALERT Inference Latency: "
                            + inferenceTimeMs + " ms"
            );

            try {

                if (released) {
                    return;
                }

                if (!task.isSuccessful()) {

                    notifyAlertError(
                            "Object Detection lỗi: "
                                    + task.getException()
                    );

                    return;
                }

                List<DetectedObject> detectedObjects =
                        task.getResult();

                List<AlertObjectInfo> alertResults =
                        new ArrayList<>();

                if (detectedObjects != null) {

                    for (DetectedObject object
                            : detectedObjects) {

                        Rect box =
                                object.getBoundingBox();

                        String objectName =
                                "Chưa phân loại";

                        float confidence = 0f;

                        if (!object.getLabels().isEmpty()) {

                            DetectedObject.Label label =
                                    object.getLabels().get(0);

                            objectName = label.getText();

                            confidence =
                                    label.getConfidence();
                        }

                        alertResults.add(
                                new AlertObjectInfo(
                                        box,
                                        objectName,
                                        confidence
                                )
                        );
                    }
                }

                // Callback ALERT
                if (alertListener != null
                        && cameraMode == CameraMode.ALERT) {

                    alertListener.onAlertObjectsDetected(
                            new ArrayList<>(alertResults),
                            inferenceTimeMs
                    );
                }

            } catch (Exception e) {

                notifyAlertError(
                        "Lỗi xử lý ALERT: "
                                + e.getMessage()
                );

            } finally {

                imageProxy.close();
                isProcessing.set(false);
            }
        });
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

        if (alertListener != null
                && !released
                && cameraMode == CameraMode.ALERT) {

            alertListener.onError(error);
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

        cameraExecutor.shutdown();
    }
}