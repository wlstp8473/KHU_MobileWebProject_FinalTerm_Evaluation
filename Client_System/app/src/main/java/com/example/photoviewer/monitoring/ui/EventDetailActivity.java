package com.example.photoviewer.monitoring.ui;

import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.activity.OnBackPressedCallback;

import com.example.photoviewer.R;
import com.example.photoviewer.monitoring.api.MonitoringApiClient;
import com.example.photoviewer.monitoring.api.MonitoringApiException;
import com.example.photoviewer.monitoring.auth.TokenManager;
import com.example.photoviewer.monitoring.model.MonitoringEvent;
import com.example.photoviewer.monitoring.util.MonitoringDateFormatter;
import com.example.photoviewer.monitoring.util.MonitoringImageDecoder;
import com.example.photoviewer.monitoring.util.MonitoringDescriptionFormatter;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import org.json.JSONException;

import java.io.IOException;
import java.net.SocketTimeoutException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Safety Monitor 이벤트 상세 화면.
 *
 * 이벤트 상세 정보 및 Edge System에서 촬영한
 * 증거 이미지를 조회한다.
 */
public class EventDetailActivity extends AppCompatActivity {

    // 화면 이동 시 전달받을 이벤트 DB ID
    public static final String EXTRA_EVENT_ID =
            "monitoring_event_id";

    private final MonitoringApiClient apiClient =
            new MonitoringApiClient();

    private final TokenManager tokenManager =
            TokenManager.getInstance();

    private final ExecutorService executor =
            Executors.newSingleThreadExecutor();

    // 상단 버튼
    private ImageButton backButton;
    private ImageButton refreshButton;

    // 상세 정보 화면 상태
    private View contentView;
    private View detailLoadingView;
    private View detailErrorContainer;
    private TextView detailErrorText;
    private MaterialButton detailRetryButton;

    // 이벤트 상세 정보
    private TextView typeText;
    private TextView statusText;
    private TextView numberText;
    private TextView occurredAtText;
    private TextView descriptionText;
    private TextView createdAtText;
    private TextView acknowledgedAtText;

    // 증거 이미지
    private ImageView evidenceImageView;
    private View imagePlaceholder;
    private View imageLoadingView;
    private View imageErrorContainer;
    private TextView imageErrorText;
    private MaterialButton imageRetryButton;

    // 이벤트 확인 처리
    private MaterialButton acknowledgeButton;
    private TextView acknowledgedMessage;

    // 현재 조회 대상
    private long eventId;

    private MonitoringEvent currentEvent;

    // 화면 상태
    private boolean isDetailLoading = false;
    private boolean isImageLoading = false;

    // 이벤트 확인 처리 상태
    private boolean isAcknowledging = false;

    private boolean destroyed = false;

    private boolean eventRefreshRequired = false;

    private static final String STATE_REFRESH_REQUIRED =
            "monitoring_event_refresh_required";
    private void configureBackNavigation() {

        getOnBackPressedDispatcher().addCallback(
                this,
                new OnBackPressedCallback(true) {

                    @Override
                    public void handleOnBackPressed() {

                        if (isAcknowledging) {

                            Toast.makeText(
                                    EventDetailActivity.this,
                                    R.string.monitoring_acknowledge_processing,
                                    Toast.LENGTH_SHORT
                            ).show();

                            return;
                        }

                        finish();
                    }
                }
        );
    }

    // ========================================
    // 1. Activity 초기화
    // ========================================

    @Override
    protected void onCreate(Bundle savedInstanceState) {

        super.onCreate(savedInstanceState);

        // 관리자 인증 상태 확인
        if (!tokenManager.hasToken()) {

            navigateToLogin();

            return;
        }

        // Intent에서 이벤트 DB ID 조회
        eventId = getIntent().getLongExtra(
                EXTRA_EVENT_ID,
                -1L
        );

        // 잘못된 이벤트 번호 차단
        if (eventId <= 0) {

            Toast.makeText(
                    this,
                    R.string.monitoring_event_detail_invalid_id,
                    Toast.LENGTH_LONG
            ).show();

            finish();

            return;
        }

        if (savedInstanceState != null) {

            eventRefreshRequired =
                    savedInstanceState.getBoolean(
                            STATE_REFRESH_REQUIRED,
                            false
                    );

            if (eventRefreshRequired) {

                setResult(RESULT_OK);
            }
        }

        setContentView(
                R.layout.activity_monitoring_event_detail
        );

        configureWindowInsets();

        initializeViews();

        initializeListeners();

        // 시스템 뒤로가기 처리
        configureBackNavigation();

        loadEventDetail();
    }

    private void configureWindowInsets() {

        View root = findViewById(
                R.id.monitoring_event_detail_root
        );

        ViewCompat.setOnApplyWindowInsetsListener(
                root,
                (view, windowInsets) -> {

                    Insets insets =
                            windowInsets.getInsets(
                                    WindowInsetsCompat.Type.systemBars()
                                            | WindowInsetsCompat.Type.displayCutout()
                            );

                    view.setPadding(
                            insets.left,
                            insets.top,
                            insets.right,
                            insets.bottom
                    );

                    return windowInsets;
                }
        );

        ViewCompat.requestApplyInsets(root);
    }

    // ========================================
    // 2. XML View 연결
    // ========================================

    private void initializeViews() {

        backButton = findViewById(
                R.id.monitoring_event_detail_back
        );

        refreshButton = findViewById(
                R.id.monitoring_event_detail_refresh
        );

        contentView = findViewById(
                R.id.monitoring_event_detail_content
        );

        detailLoadingView = findViewById(
                R.id.monitoring_event_detail_loading
        );

        detailErrorContainer = findViewById(
                R.id.monitoring_event_detail_error_container
        );

        detailErrorText = findViewById(
                R.id.monitoring_event_detail_error
        );

        detailRetryButton = findViewById(
                R.id.monitoring_event_detail_retry
        );

        // 이벤트 정보
        typeText = findViewById(
                R.id.monitoring_event_detail_type
        );

        statusText = findViewById(
                R.id.monitoring_event_detail_status
        );

        numberText = findViewById(
                R.id.monitoring_event_detail_number
        );

        occurredAtText = findViewById(
                R.id.monitoring_event_detail_occurred_at
        );

        descriptionText = findViewById(
                R.id.monitoring_event_detail_description
        );

        createdAtText = findViewById(
                R.id.monitoring_event_detail_created_at
        );

        acknowledgedAtText = findViewById(
                R.id.monitoring_event_detail_acknowledged_at
        );

        // 증거 이미지
        evidenceImageView = findViewById(
                R.id.monitoring_evidence_image_view
        );

        imagePlaceholder = findViewById(
                R.id.monitoring_evidence_image_placeholder
        );

        imageLoadingView = findViewById(
                R.id.monitoring_evidence_image_loading
        );

        imageErrorContainer = findViewById(
                R.id.monitoring_evidence_image_error_container
        );

        imageErrorText = findViewById(
                R.id.monitoring_evidence_image_error
        );

        imageRetryButton = findViewById(
                R.id.monitoring_evidence_image_retry
        );

        // 이벤트 확인 처리
        acknowledgeButton = findViewById(
                R.id.monitoring_event_detail_acknowledge
        );

        acknowledgedMessage = findViewById(
                R.id.monitoring_event_detail_acknowledged_message
        );
    }


    /**
     * 현재 이벤트의 확인 처리 가능 여부를 반환한다.
     */
    private boolean canAcknowledgeEvent() {

        return currentEvent != null
                && MonitoringEvent.STATUS_UNCONFIRMED.equals(
                currentEvent.status
        )
                && !isDetailLoading
                && !isImageLoading
                && !isAcknowledging
                && canUpdateUi();
    }

    /**
     * 이벤트 확인 처리 전 관리자에게 확인 Dialog를 표시한다.
     */
    private void showAcknowledgeDialog() {

        if (!canAcknowledgeEvent()) {
            return;
        }

        if (!tokenManager.hasToken()) {

            navigateToLogin();

            return;
        }

        new MaterialAlertDialogBuilder(this)
                .setTitle(
                        R.string.monitoring_acknowledge_dialog_title
                )
                .setMessage(
                        R.string.monitoring_acknowledge_dialog_message
                )
                .setNegativeButton(
                        R.string.monitoring_cancel,
                        (dialog, which) -> dialog.dismiss()
                )
                .setPositiveButton(
                        R.string.monitoring_acknowledge_dialog_confirm,
                        (dialog, which) -> acknowledgeCurrentEvent()
                )
                .show();
    }


    /**
     * 현재 이벤트를 확인 완료 상태로 변경한다.
     */
    private void acknowledgeCurrentEvent() {

        if (!canAcknowledgeEvent()) {
            return;
        }

        String token = tokenManager.getToken();

        if (token == null) {

            navigateToLogin();

            return;
        }

        // 요청 중 중복 확인 처리 방지
        isAcknowledging = true;

        // PATCH 요청 이후에는 서버 상태가 변경되었을
        // 가능성이 있으므로 이전 화면의 재조회가 필요하다.
        eventRefreshRequired = true;

        setResult(RESULT_OK);

        updateButtons();

        executor.execute(() -> {

            try {

                // Django PATCH API 호출
                MonitoringEvent updatedEvent =
                        apiClient.acknowledgeEvent(
                                token,
                                eventId
                        );

                // 요청 이벤트와 응답 이벤트 일치 확인
                if (updatedEvent.id != eventId) {

                    throw new JSONException(
                            "Unexpected event ID."
                    );
                }

                // 확인 처리 상태 검증
                if (!updatedEvent.isConfirmed()) {

                    throw new JSONException(
                            "Event is not confirmed."
                    );
                }

                // 관리자 확인 일시 검증
                if (updatedEvent.acknowledgedAt == null
                        || updatedEvent.acknowledgedAt.trim().isEmpty()) {

                    throw new JSONException(
                            "Acknowledged timestamp is missing."
                    );
                }

                runOnUiThread(() -> {

                    if (!canApplyResponse(token)) {
                        return;
                    }

                    isAcknowledging = false;

                    // 서버에서 반환한 최신 이벤트 저장
                    currentEvent = updatedEvent;

                    // 상세 정보만 갱신
                    renderEventDetail(updatedEvent);

                    updateButtons();

                    // 다음 단계에서 이전 화면 갱신에 활용
                    setResult(RESULT_OK);

                    Toast.makeText(
                            this,
                            R.string.monitoring_acknowledge_success,
                            Toast.LENGTH_SHORT
                    ).show();
                });

            } catch (MonitoringApiException exception) {

                handleAcknowledgeHttpError(
                        exception,
                        token
                );

            } catch (SocketTimeoutException exception) {

                postAcknowledgeError(
                        R.string.monitoring_acknowledge_network_error,
                        token
                );

            } catch (IOException exception) {

                postAcknowledgeError(
                        R.string.monitoring_acknowledge_network_error,
                        token
                );

            } catch (JSONException exception) {

                postAcknowledgeError(
                        R.string.monitoring_acknowledge_response_error,
                        token
                );

            } catch (IllegalArgumentException exception) {

                postAcknowledgeError(
                        R.string.monitoring_acknowledge_error,
                        token
                );
            }
        });
    }


    /**
     * 이벤트 확인 처리 중 HTTP 오류를 처리한다.
     */
    private void handleAcknowledgeHttpError(
            MonitoringApiException exception,
            String requestToken
    ) {

        // 인증 실패 또는 관리자 권한 상실
        if (exception.isUnauthorized()
                || exception.isForbidden()) {

            runOnUiThread(() -> {

                if (!canApplyResponse(requestToken)) {
                    return;
                }

                tokenManager.clearToken();

                Toast.makeText(
                        this,
                        exception.isForbidden()
                                ? R.string.monitoring_error_forbidden
                                : R.string.monitoring_session_expired,
                        Toast.LENGTH_LONG
                ).show();

                navigateToLogin();
            });

            return;
        }

        // 이벤트가 삭제된 경우
        if (exception.isNotFound()) {

            runOnUiThread(() -> {

                if (!canApplyResponse(requestToken)) {
                    return;
                }

                isAcknowledging = false;

                resetImageState();

                showDetailError(
                        R.string.monitoring_event_detail_not_found
                );
            });

            return;
        }

        // Django 서버 오류
        if (exception.isServerError()) {

            postAcknowledgeError(
                    R.string.monitoring_acknowledge_response_error,
                    requestToken
            );

            return;
        }

        // 기타 HTTP 오류
        postAcknowledgeError(
                R.string.monitoring_acknowledge_error,
                requestToken
        );
    }


    /**
     * 확인 처리 실패 시 기존 상세 정보를 유지하고
     * 서버의 최신 상태를 다시 확인할 수 있도록 안내한다.
     */
    private void postAcknowledgeError(
            int messageResId,
            String requestToken
    ) {

        runOnUiThread(() -> {

            if (!canApplyResponse(requestToken)) {
                return;
            }

            isAcknowledging = false;

            // 이전 상태만으로 재확인 처리를 진행하지 않도록
            // 최신 상세 조회 전까지 버튼을 제한한다.
            currentEvent = null;

            updateButtons();

            Toast.makeText(
                    this,
                    messageResId,
                    Toast.LENGTH_LONG
            ).show();
        });
    }

    // ========================================
    // 3. 사용자 이벤트 리스너
    // ========================================


    private void initializeListeners() {

        backButton.setOnClickListener(
                view -> finish()
        );

        refreshButton.setOnClickListener(
                view -> loadEventDetail()
        );

        detailRetryButton.setOnClickListener(
                view -> loadEventDetail()
        );

        imageRetryButton.setOnClickListener(
                view -> loadEvidenceImage()
        );

        // 이벤트 확인 처리 Dialog
        acknowledgeButton.setOnClickListener(
                view -> showAcknowledgeDialog()
        );

        // 상세 정보 조회 전에는 비활성화
        acknowledgeButton.setEnabled(false);
    }

    // ========================================
    // 4. 이벤트 상세 정보 조회
    // ========================================

    private void loadEventDetail() {

        if (isDetailLoading
                || isImageLoading
                || isAcknowledging
                || !canUpdateUi()) {

            return;
        }

        String token = tokenManager.getToken();

        if (token == null) {

            navigateToLogin();

            return;
        }

        prepareDetailLoading();

        executor.execute(() -> {

            try {

                MonitoringEvent event =
                        apiClient.getEventDetail(
                                token,
                                eventId
                        );

                // 요청 대상과 응답 대상이 동일한지 확인
                if (event.id != eventId) {

                    throw new JSONException(
                            "Unexpected event ID."
                    );
                }

                runOnUiThread(() -> {

                    if (!canApplyResponse(token)) {
                        return;
                    }

                    isDetailLoading = false;

                    currentEvent = event;

                    renderEventDetail(event);

                    updateButtons();

                    // 상세 정보 조회 성공 후 증거 이미지 조회
                    loadEvidenceImage();
                });

            } catch (MonitoringApiException exception) {

                handleHttpError(
                        exception,
                        token,
                        false
                );

            } catch (SocketTimeoutException exception) {

                postError(
                        R.string.monitoring_error_timeout,
                        token,
                        false
                );

            } catch (IOException exception) {

                postError(
                        R.string.monitoring_error_network,
                        token,
                        false
                );

            } catch (JSONException exception) {

                postError(
                        R.string.monitoring_error_response,
                        token,
                        false
                );

            } catch (IllegalArgumentException exception) {

                postError(
                        R.string.monitoring_error_unknown,
                        token,
                        false
                );
            }
        });
    }

    // ========================================
    // 5. 이벤트 상세 정보 화면 표시
    // ========================================

    private void renderEventDetail(
            MonitoringEvent event
    ) {

        typeText.setText(
                getEventTypeResId(event)
        );

        numberText.setText(
                getString(
                        R.string.monitoring_event_detail_number,
                        event.id
                )
        );

        occurredAtText.setText(
                MonitoringDateFormatter.formatDateTime(
                        event.occurredAt
                )
        );

        createdAtText.setText(
                MonitoringDateFormatter.formatDateTime(
                        event.createdAt
                )
        );


// 이벤트 설명 및 감지 근거 표시
        int descriptionResId =
                MonitoringDescriptionFormatter.resolveResId(
                        event.eventType,
                        event.description
                );

        if (descriptionResId != 0) {

            descriptionText.setText(descriptionResId);

        } else {

            // 변환할 수 없는 설명은 원본 유지
            descriptionText.setText(event.description);
        }

        // 관리자 확인 일시
        if (event.isConfirmed()) {

            acknowledgedAtText.setText(
                    MonitoringDateFormatter.formatDateTime(
                            event.acknowledgedAt
                    )
            );

        } else if (
                MonitoringEvent.STATUS_UNCONFIRMED.equals(
                        event.status
                )
        ) {

            acknowledgedAtText.setText(
                    R.string.monitoring_event_detail_not_acknowledged
            );

        } else {

            acknowledgedAtText.setText(
                    R.string.monitoring_status_unknown
            );
        }

        bindEventStatus(event);


        boolean isUnconfirmed =
                MonitoringEvent.STATUS_UNCONFIRMED.equals(
                        event.status
                );

// 미확인 이벤트만 확인 처리 버튼 표시
        acknowledgeButton.setVisibility(
                isUnconfirmed
                        ? View.VISIBLE
                        : View.GONE
        );

// 확인 완료 이벤트 안내
        acknowledgedMessage.setVisibility(
                event.isConfirmed()
                        ? View.VISIBLE
                        : View.GONE
        );

        updateButtons();

        detailLoadingView.setVisibility(View.GONE);

        detailErrorContainer.setVisibility(View.GONE);

        contentView.setVisibility(View.VISIBLE);
    }

    // ========================================
    // 6. 이벤트 유형 및 상태 처리
    // ========================================

    private int getEventTypeResId(
            MonitoringEvent event
    ) {

        if (MonitoringEvent.TYPE_RESTRICTED_ENTRY
                .equals(event.eventType)) {

            return R.string.monitoring_type_restricted_entry;
        }

        if (MonitoringEvent.TYPE_FALL_SUSPECTED
                .equals(event.eventType)) {

            return R.string.monitoring_type_fall_suspected;
        }

        return R.string.monitoring_type_unknown;
    }

    private void bindEventStatus(
            MonitoringEvent event
    ) {

        int statusResId;
        int textColorResId;
        int backgroundColorResId;

        if (MonitoringEvent.STATUS_CONFIRMED
                .equals(event.status)) {

            statusResId =
                    R.string.monitoring_status_confirmed;

            textColorResId =
                    R.color.monitoring_success;

            backgroundColorResId =
                    R.color.monitoring_success_light;

        } else if (MonitoringEvent.STATUS_UNCONFIRMED
                .equals(event.status)) {

            statusResId =
                    R.string.monitoring_status_unconfirmed;

            textColorResId =
                    R.color.monitoring_text_primary;

            backgroundColorResId =
                    R.color.monitoring_warning_light;

        } else {

            statusResId =
                    R.string.monitoring_status_unknown;

            textColorResId =
                    R.color.monitoring_text_secondary;

            backgroundColorResId =
                    R.color.monitoring_background;
        }

        statusText.setText(statusResId);

        statusText.setTextColor(
                ContextCompat.getColor(
                        this,
                        textColorResId
                )
        );

        ViewCompat.setBackgroundTintList(
                statusText,
                ColorStateList.valueOf(
                        ContextCompat.getColor(
                                this,
                                backgroundColorResId
                        )
                )
        );
    }

    // ========================================
    // 7. 증거 이미지 조회
    // ========================================

    private void loadEvidenceImage() {

        if (isDetailLoading
                || isImageLoading
                || isAcknowledging
                || currentEvent == null
                || !canUpdateUi()) {

            return;
        }

        String token = tokenManager.getToken();

        if (token == null) {

            navigateToLogin();

            return;
        }

        prepareImageLoading();

        executor.execute(() -> {

            byte[] imageData;

            // ------------------------------------
            // 7-1. Django 서버에서 이미지 다운로드
            // ------------------------------------

            try {

                imageData = apiClient.getEventImage(
                        token,
                        eventId
                );

            } catch (MonitoringApiException exception) {

                handleHttpError(
                        exception,
                        token,
                        true
                );

                return;

            } catch (SocketTimeoutException exception) {

                postError(
                        R.string.monitoring_error_timeout,
                        token,
                        true
                );

                return;

            } catch (IOException
                     | IllegalArgumentException exception) {

                postError(
                        R.string.monitoring_evidence_image_error,
                        token,
                        true
                );

                return;
            }

            // ------------------------------------
            // 7-2. 이미지 바이너리 → Bitmap 변환
            // ------------------------------------

            final Bitmap bitmap;

            try {

                bitmap = MonitoringImageDecoder.decode(
                        imageData
                );

            } catch (IOException
                     | IllegalArgumentException exception) {

                postError(
                        R.string.monitoring_evidence_image_decode_error,
                        token,
                        true
                );

                return;
            }

            // ------------------------------------
            // 7-3. UI 스레드에서 이미지 표시
            // ------------------------------------

            runOnUiThread(() -> {

                if (!canApplyResponse(token)) {

                    // 화면에 전달되지 않은 Bitmap 해제
                    bitmap.recycle();

                    return;
                }

                renderEvidenceImage(bitmap);
            });
        });
    }

    private void renderEvidenceImage(Bitmap bitmap) {

        evidenceImageView.setImageBitmap(bitmap);

        evidenceImageView.setVisibility(View.VISIBLE);

        imagePlaceholder.setVisibility(View.GONE);

        imageLoadingView.setVisibility(View.GONE);

        imageErrorContainer.setVisibility(View.GONE);

        isImageLoading = false;

        updateButtons();
    }

    // ========================================
    // 8. 로딩 상태 처리
    // ========================================

    private void prepareDetailLoading() {

        isDetailLoading = true;

        currentEvent = null;

        contentView.setVisibility(View.GONE);

        detailErrorContainer.setVisibility(View.GONE);

        detailErrorText.setText("");

        detailLoadingView.setVisibility(View.VISIBLE);

        resetImageState();

        updateButtons();
    }

    private void prepareImageLoading() {

        isImageLoading = true;

        evidenceImageView.setImageDrawable(null);

        evidenceImageView.setVisibility(View.GONE);

        imagePlaceholder.setVisibility(View.GONE);

        imageErrorContainer.setVisibility(View.GONE);

        imageErrorText.setText("");

        imageLoadingView.setVisibility(View.VISIBLE);

        updateButtons();
    }

    private void resetImageState() {

        evidenceImageView.setImageDrawable(null);

        evidenceImageView.setVisibility(View.GONE);

        imageLoadingView.setVisibility(View.GONE);

        imageErrorContainer.setVisibility(View.GONE);

        imagePlaceholder.setVisibility(View.VISIBLE);
    }


    private void updateButtons() {

        boolean busy =
                isDetailLoading
                        || isImageLoading
                        || isAcknowledging;

        // 조회 및 확인 처리 중 중복 요청 차단
        refreshButton.setEnabled(!busy);

        detailRetryButton.setEnabled(!busy);

        imageRetryButton.setEnabled(
                !busy && currentEvent != null
        );

        // 확인 처리 중 화면 이탈 제한
        backButton.setEnabled(!isAcknowledging);

        // 미확인 이벤트에 대해서만 버튼 활성화
        acknowledgeButton.setEnabled(
                canAcknowledgeEvent()
        );

        acknowledgeButton.setText(
                isAcknowledging
                        ? R.string.monitoring_acknowledge_processing
                        : R.string.monitoring_acknowledge_event
        );
    }

    // ========================================
    // 9. HTTP 및 네트워크 오류 처리
    // ========================================

    private void handleHttpError(
            MonitoringApiException exception,
            String requestToken,
            boolean imageRequest
    ) {

        // 상세 정보와 이미지 모두 관리자 인증 필요
        if (exception.isUnauthorized()
                || exception.isForbidden()) {

            runOnUiThread(() -> {

                if (!canApplyResponse(requestToken)) {
                    return;
                }

                tokenManager.clearToken();

                Toast.makeText(
                        this,
                        exception.isForbidden()
                                ? R.string.monitoring_error_forbidden
                                : R.string.monitoring_session_expired,
                        Toast.LENGTH_LONG
                ).show();

                navigateToLogin();
            });

            return;
        }

        if (exception.isNotFound()) {

            postError(
                    imageRequest
                            ? R.string.monitoring_evidence_image_not_found
                            : R.string.monitoring_event_detail_not_found,
                    requestToken,
                    imageRequest
            );

            return;
        }

        if (exception.isServerError()) {

            postError(
                    R.string.monitoring_error_server,
                    requestToken,
                    imageRequest
            );

            return;
        }

        postError(
                imageRequest
                        ? R.string.monitoring_evidence_image_error
                        : R.string.monitoring_error_unknown,
                requestToken,
                imageRequest
        );
    }

    private void postError(
            int messageResId,
            String requestToken,
            boolean imageRequest
    ) {

        runOnUiThread(() -> {

            if (!canApplyResponse(requestToken)) {
                return;
            }

            if (imageRequest) {

                showImageError(messageResId);

            } else {

                showDetailError(messageResId);
            }
        });
    }

    private void showDetailError(
            int messageResId
    ) {

        isDetailLoading = false;

        currentEvent = null;

        contentView.setVisibility(View.GONE);

        detailLoadingView.setVisibility(View.GONE);

        detailErrorText.setText(messageResId);

        detailErrorContainer.setVisibility(View.VISIBLE);

        updateButtons();
    }

    private void showImageError(
            int messageResId
    ) {

        isImageLoading = false;

        evidenceImageView.setImageDrawable(null);

        evidenceImageView.setVisibility(View.GONE);

        imagePlaceholder.setVisibility(View.GONE);

        imageLoadingView.setVisibility(View.GONE);

        imageErrorText.setText(messageResId);

        imageErrorContainer.setVisibility(View.VISIBLE);

        // 기존 이벤트 상세 정보는 유지한다.
        updateButtons();
    }

    // ========================================
    // 10. 인증 및 UI 상태 확인
    // ========================================

    private boolean canUpdateUi() {

        return !destroyed
                && !isFinishing()
                && !isDestroyed();
    }

    private boolean canApplyResponse(
            String requestToken
    ) {

        if (!canUpdateUi()) {
            return false;
        }

        if (!requestToken.equals(tokenManager.getToken())) {

            navigateToLogin();

            return false;
        }

        return true;
    }

    private void navigateToLogin() {

        Intent intent = new Intent(
                this,
                LoginActivity.class
        );

        intent.addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK
                        | Intent.FLAG_ACTIVITY_CLEAR_TASK
        );

        startActivity(intent);

        finish();
    }


    @Override
    protected void onSaveInstanceState(Bundle outState) {

        outState.putBoolean(
                STATE_REFRESH_REQUIRED,
                eventRefreshRequired
        );

        super.onSaveInstanceState(outState);
    }

    // ========================================
    // 11. Activity 생명주기 관리
    // ========================================

    @Override
    protected void onDestroy() {

        destroyed = true;

        executor.shutdownNow();

        if (evidenceImageView != null) {

            evidenceImageView.setImageDrawable(null);
        }

        currentEvent = null;

        super.onDestroy();
    }
}
