package com.example.photoviewer.monitoring.ui;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ImageButton;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;

import com.example.photoviewer.R;
import com.example.photoviewer.monitoring.adapter.MonitoringEventAdapter;
import com.example.photoviewer.monitoring.api.MonitoringApiClient;
import com.example.photoviewer.monitoring.api.MonitoringApiException;
import com.example.photoviewer.monitoring.api.MonitoringConfig;
import com.example.photoviewer.monitoring.auth.TokenManager;
import com.example.photoviewer.monitoring.model.EventListResponse;
import com.example.photoviewer.monitoring.model.MonitoringEvent;

import com.google.android.material.button.MaterialButton;

import org.json.JSONException;

import java.io.IOException;
import java.net.SocketTimeoutException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Safety Monitor 전체 이벤트 목록 화면.
 *
 * 서버 측 필터링 및 페이지네이션을 지원한다.
 */
public class EventListActivity extends AppCompatActivity {
    private static final int PAGE_SIZE =
            MonitoringConfig.DEFAULT_PAGE_SIZE;
    private static final String STATE_TYPE =
            "event_type_position";

    private static final String STATE_STATUS =
            "event_status_position";

    private static final String STATE_PAGE =
            "event_current_page";

    private final MonitoringApiClient apiClient =
            new MonitoringApiClient();

    private final TokenManager tokenManager =
            TokenManager.getInstance();

    private final ExecutorService executor =
            Executors.newSingleThreadExecutor();

    // 상단 버튼
    private ImageButton backButton;
    private ImageButton refreshButton;

    // 필터 영역
    private Spinner typeSpinner;
    private Spinner statusSpinner;
    private MaterialButton resetButton;

    // 이벤트 목록
    private TextView countText;
    private RecyclerView recyclerView;
    private MonitoringEventAdapter eventAdapter;

    // 페이지네이션
    private TextView pageText;
    private MaterialButton previousButton;
    private MaterialButton nextButton;

    // 화면 상태
    private View loadingView;
    private View errorContainer;
    private TextView errorText;
    private TextView emptyText;
    private MaterialButton retryButton;

    // 현재 조회 조건
    private int selectedTypePosition = 0;
    private int selectedStatusPosition = 0;

    private int currentPage = 1;
    private int totalPages = 1;

    private boolean hasPreviousPage = false;
    private boolean hasNextPage = false;

    private boolean isLoading = false;
    private boolean destroyed = false;

    private boolean eventStateChanged = false;

    private static final String STATE_EVENT_CHANGED =
            "monitoring_event_state_changed";


    /**
     * 이벤트 상세 화면의 상태 변경 결과를 전달받는다.
     */
    private final ActivityResultLauncher<Intent>
            eventDetailLauncher =
            registerForActivityResult(
                    new ActivityResultContracts.StartActivityForResult(),
                    result -> {

                        if (result.getResultCode() == RESULT_OK
                                && canUpdateUi()) {

                            // 이벤트 상태가 변경되었거나
                            // 최신 상태 확인이 필요한 상황
                            eventStateChanged = true;

                            // 대시보드에도 변경 사실 전달
                            setResult(RESULT_OK);

                            // 현재 필터 및 페이지를 기준으로 재조회
                            loadEvents();
                        }
                    }
            );

    // ========================================
    // 1. Activity 초기화
    // ========================================

    @Override
    protected void onCreate(Bundle savedInstanceState) {

        super.onCreate(savedInstanceState);

        // 로그인하지 않은 사용자의 접근 차단
        if (!tokenManager.hasToken()) {

            navigateToLogin();

            return;
        }

        setContentView(
                R.layout.activity_monitoring_event_list
        );

        configureWindowInsets();

        initializeViews();

        initializeRecyclerView();

        restoreState(savedInstanceState);

        initializeListeners();

        loadEvents();
    }

    private void configureWindowInsets() {

        View root = findViewById(
                R.id.monitoring_event_list_root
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
                R.id.monitoring_event_list_back
        );

        refreshButton = findViewById(
                R.id.monitoring_event_list_refresh
        );

        typeSpinner = findViewById(
                R.id.monitoring_event_type_filter
        );

        statusSpinner = findViewById(
                R.id.monitoring_event_status_filter
        );

        resetButton = findViewById(
                R.id.monitoring_event_list_reset
        );

        countText = findViewById(
                R.id.monitoring_event_list_count
        );

        recyclerView = findViewById(
                R.id.monitoring_event_list_recycler
        );

        pageText = findViewById(
                R.id.monitoring_event_list_page
        );

        previousButton = findViewById(
                R.id.monitoring_event_list_previous
        );

        nextButton = findViewById(
                R.id.monitoring_event_list_next
        );

        loadingView = findViewById(
                R.id.monitoring_event_list_loading
        );

        errorContainer = findViewById(
                R.id.monitoring_event_list_error_container
        );

        errorText = findViewById(
                R.id.monitoring_event_list_error
        );

        emptyText = findViewById(
                R.id.monitoring_event_list_empty
        );

        retryButton = findViewById(
                R.id.monitoring_event_list_retry
        );

        // Spinner 상태는 Activity에서 직접 관리한다.
        typeSpinner.setSaveEnabled(false);
        statusSpinner.setSaveEnabled(false);
    }


    /**
     * 선택한 이벤트의 상세 화면으로 이동한다.
     */

    private void openEventDetail(MonitoringEvent event) {

        if (isLoading || !canUpdateUi()) {
            return;
        }

        if (!tokenManager.hasToken()) {

            navigateToLogin();

            return;
        }

        if (event == null || event.id <= 0) {

            Toast.makeText(
                    this,
                    R.string.monitoring_event_detail_invalid_id,
                    Toast.LENGTH_SHORT
            ).show();

            return;
        }

        Intent intent = new Intent(
                this,
                EventDetailActivity.class
        );

        intent.putExtra(
                EventDetailActivity.EXTRA_EVENT_ID,
                event.id
        );

        eventDetailLauncher.launch(intent);
    }


    // ========================================
    // 3. RecyclerView 초기화
    // ========================================
    private void initializeRecyclerView() {

        recyclerView.setLayoutManager(
                new LinearLayoutManager(this)
        );

        // 이벤트 카드 클릭 시 상세 화면 이동
        eventAdapter = new MonitoringEventAdapter(
                this::openEventDetail
        );

        recyclerView.setAdapter(eventAdapter);
    }

    // ========================================
    // 4. 화면 상태 복원
    // ========================================

    private void restoreState(
            Bundle savedInstanceState
    ) {

        if (savedInstanceState != null) {

            selectedTypePosition =
                    savedInstanceState.getInt(
                            STATE_TYPE,
                            0
                    );

            selectedStatusPosition =
                    savedInstanceState.getInt(
                            STATE_STATUS,
                            0
                    );

            currentPage =
                    Math.max(
                            1,
                            savedInstanceState.getInt(
                                    STATE_PAGE,
                                    1
                            )
                    );

            eventStateChanged = savedInstanceState.getBoolean(
                    STATE_EVENT_CHANGED,
                    false
            );

            if (eventStateChanged) {

                setResult(RESULT_OK);
            }
        }

        selectedTypePosition =
                Math.max(
                        0,
                        Math.min(
                                selectedTypePosition,
                                typeSpinner.getCount() - 1
                        )
                );

        selectedStatusPosition =
                Math.max(
                        0,
                        Math.min(
                                selectedStatusPosition,
                                statusSpinner.getCount() - 1
                        )
                );

        typeSpinner.setSelection(
                selectedTypePosition,
                false
        );

        statusSpinner.setSelection(
                selectedStatusPosition,
                false
        );
    }

    // ========================================
    // 5. 사용자 이벤트 리스너
    // ========================================

    private void initializeListeners() {

        // 관리자 대시보드로 복귀
        backButton.setOnClickListener(
                view -> finish()
        );

        // 현재 조회 조건 및 페이지 유지
        refreshButton.setOnClickListener(
                view -> loadEvents()
        );

        retryButton.setOnClickListener(
                view -> loadEvents()
        );

        resetButton.setOnClickListener(
                view -> resetFilters()
        );

        previousButton.setOnClickListener(view -> {

            if (isLoading
                    || !hasPreviousPage
                    || currentPage <= 1) {

                return;
            }

            currentPage--;

            loadEvents();
        });

        nextButton.setOnClickListener(view -> {

            if (isLoading
                    || !hasNextPage) {

                return;
            }

            currentPage++;

            loadEvents();
        });

        // 공통 Spinner 선택 리스너
        AdapterView.OnItemSelectedListener
                filterListener =
                new AdapterView.OnItemSelectedListener() {

                    @Override
                    public void onItemSelected(
                            AdapterView<?> parent,
                            View view,
                            int position,
                            long id
                    ) {

                        handleFilterChanged();
                    }

                    @Override
                    public void onNothingSelected(
                            AdapterView<?> parent
                    ) {
                    }
                };

        typeSpinner.setOnItemSelectedListener(
                filterListener
        );

        statusSpinner.setOnItemSelectedListener(
                filterListener
        );
    }

    // ========================================
    // 6. 필터 변경 및 초기화
    // ========================================

    private void handleFilterChanged() {

        if (isLoading || destroyed || isFinishing()) {
            return;
        }

        int newTypePosition =
                typeSpinner.getSelectedItemPosition();

        int newStatusPosition =
                statusSpinner.getSelectedItemPosition();

        // 초기 Spinner 콜백 및 동일 조건 중복 조회 방지
        if (newTypePosition == selectedTypePosition
                && newStatusPosition == selectedStatusPosition) {

            return;
        }

        selectedTypePosition = newTypePosition;

        selectedStatusPosition = newStatusPosition;

        // 필터 변경 시 첫 번째 페이지부터 조회
        currentPage = 1;

        loadEvents();
    }

    private void resetFilters() {

        if (isLoading || destroyed || isFinishing()) {
            return;
        }

        selectedTypePosition = 0;
        selectedStatusPosition = 0;

        currentPage = 1;

        typeSpinner.setSelection(0, false);

        statusSpinner.setSelection(0, false);

        loadEvents();
    }

    /**
     * Spinner 선택 위치를 Django API 요청값으로 변환.
     */
    private String getSelectedEventType() {

        switch (selectedTypePosition) {

            case 1:

                return MonitoringEvent
                        .TYPE_RESTRICTED_ENTRY;

            case 2:

                return MonitoringEvent
                        .TYPE_FALL_SUSPECTED;

            default:

                return null;
        }
    }

    private String getSelectedEventStatus() {

        switch (selectedStatusPosition) {

            case 1:

                return MonitoringEvent
                        .STATUS_UNCONFIRMED;

            case 2:

                return MonitoringEvent
                        .STATUS_CONFIRMED;

            default:

                return null;
        }
    }

    // ========================================
    // 7. 이벤트 목록 API 조회
    // ========================================

    private void loadEvents() {

        if (isLoading || !canUpdateUi()) {
            return;
        }

        String token = tokenManager.getToken();

        if (token == null) {

            navigateToLogin();

            return;
        }

        // 요청에 사용할 조회 조건을 고정한다.
        final int requestPage = currentPage;

        final String requestType =
                getSelectedEventType();

        final String requestStatus =
                getSelectedEventStatus();

        prepareLoading();

        executor.execute(() -> {

            try {

                EventListResponse response =
                        apiClient.getEvents(
                                token,
                                requestType,
                                requestStatus,
                                requestPage,
                                PAGE_SIZE
                        );

                runOnUiThread(() -> {

                    if (!canUpdateUi()) {
                        return;
                    }

                    if (!token.equals(
                            tokenManager.getToken()
                    )) {

                        navigateToLogin();

                        return;
                    }

                    renderEvents(
                            response,
                            requestPage
                    );
                });

            } catch (MonitoringApiException exception) {

                handleHttpError(
                        exception,
                        token,
                        requestPage
                );

            } catch (SocketTimeoutException exception) {

                postError(
                        R.string.monitoring_error_timeout,
                        token
                );

            } catch (IOException exception) {

                postError(
                        R.string.monitoring_error_network,
                        token
                );

            } catch (JSONException exception) {

                postError(
                        R.string.monitoring_error_response,
                        token
                );

            } catch (IllegalArgumentException exception) {

                postError(
                        R.string.monitoring_error_unknown,
                        token
                );
            }
        });
    }

    // ========================================
    // 8. 서버 응답 데이터 화면 표시
    // ========================================

    private void renderEvents(
            EventListResponse response,
            int requestPage
    ) {

        currentPage = requestPage;

        // 이벤트가 0건이어도 1 / 1 표시
        totalPages =
                Math.max(
                        1,
                        (int) Math.ceil(
                                response.count
                                        / (double) PAGE_SIZE
                        )
                );

        hasPreviousPage =
                response.hasPreviousPage();

        hasNextPage =
                response.hasNextPage();

        // 서버의 전체 조회 결과 수
        countText.setText(
                getString(
                        R.string.monitoring_event_result_count,
                        response.count
                )
        );

        // 현재 페이지 / 전체 페이지
        pageText.setText(
                getString(
                        R.string.monitoring_page_info,
                        currentPage,
                        totalPages
                )
        );

        // 현재 페이지 이벤트 목록 갱신
        eventAdapter.submitEvents(
                response.results
        );

        loadingView.setVisibility(View.GONE);

        errorContainer.setVisibility(View.GONE);

        boolean empty =
                response.results.isEmpty();

        recyclerView.setVisibility(
                empty ? View.GONE : View.VISIBLE
        );

        emptyText.setVisibility(
                empty ? View.VISIBLE : View.GONE
        );

        if (!empty) {

            recyclerView.scrollToPosition(0);
        }

        setLoading(false);
    }

    // ========================================
    // 9. HTTP 및 네트워크 오류 처리
    // ========================================

    private void handleHttpError(
            MonitoringApiException exception,
            String requestToken,
            int requestPage
    ) {

        // 인증 만료 또는 관리자 권한 상실
        if (exception.isUnauthorized()
                || exception.isForbidden()) {

            runOnUiThread(() -> {

                if (!canUpdateUi()) {
                    return;
                }

                if (!requestToken.equals(
                        tokenManager.getToken()
                )) {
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

        // 데이터 변경으로 기존 페이지가 사라진 경우
        // 첫 페이지부터 다시 조회한다.
        if (exception.isNotFound()
                && requestPage > 1) {

            runOnUiThread(() -> {

                if (!canUpdateUi()) {
                    return;
                }

                if (!requestToken.equals(
                        tokenManager.getToken()
                )) {

                    navigateToLogin();

                    return;
                }

                currentPage = 1;

                setLoading(false);

                loadEvents();
            });

            return;
        }

        if (exception.isServerError()) {

            postError(
                    R.string.monitoring_error_server,
                    requestToken
            );

        } else {

            postError(
                    R.string.monitoring_error_unknown,
                    requestToken
            );
        }
    }

    private void postError(
            int messageResId,
            String requestToken
    ) {

        runOnUiThread(() -> {

            if (!canUpdateUi()) {
                return;
            }

            if (!requestToken.equals(
                    tokenManager.getToken()
            )) {

                navigateToLogin();

                return;
            }

            showError(messageResId);
        });
    }

    // ========================================
    // 10. 화면 상태 관리
    // ========================================

    private void prepareLoading() {

        hasPreviousPage = false;
        hasNextPage = false;

        countText.setText(
                R.string.monitoring_event_result_placeholder
        );

        pageText.setText(
                R.string.monitoring_page_placeholder
        );

        // 이전 조회 조건의 목록이 표시되지 않도록 초기화
        eventAdapter.clearEvents();

        recyclerView.setVisibility(View.GONE);

        emptyText.setVisibility(View.GONE);

        errorContainer.setVisibility(View.GONE);

        errorText.setText("");

        loadingView.setVisibility(View.VISIBLE);

        setLoading(true);
    }

    private void setLoading(boolean loading) {

        isLoading = loading;

        refreshButton.setEnabled(!loading);

        retryButton.setEnabled(!loading);

        typeSpinner.setEnabled(!loading);

        statusSpinner.setEnabled(!loading);

        resetButton.setEnabled(!loading);

        previousButton.setEnabled(
                !loading && hasPreviousPage
        );

        nextButton.setEnabled(
                !loading && hasNextPage
        );
    }

    private void showError(int messageResId) {

        hasPreviousPage = false;
        hasNextPage = false;

        recyclerView.setVisibility(View.GONE);

        emptyText.setVisibility(View.GONE);

        loadingView.setVisibility(View.GONE);

        errorText.setText(messageResId);

        errorContainer.setVisibility(View.VISIBLE);

        setLoading(false);
    }

    private boolean canUpdateUi() {

        return !destroyed
                && !isFinishing()
                && !isDestroyed();
    }

    // ========================================
    // 11. 로그인 화면 이동
    // ========================================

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

    // ========================================
    // 12. Activity 생명주기 관리
    // ========================================

    @Override
    protected void onSaveInstanceState(
            Bundle outState
    ) {

        outState.putInt(
                STATE_TYPE,
                selectedTypePosition
        );

        outState.putInt(
                STATE_STATUS,
                selectedStatusPosition
        );

        outState.putInt(
                STATE_PAGE,
                currentPage
        );

        outState.putBoolean(
                STATE_EVENT_CHANGED,
                eventStateChanged
        );

        super.onSaveInstanceState(outState);
    }

    @Override
    protected void onDestroy() {

        destroyed = true;

        executor.shutdownNow();

        super.onDestroy();
    }
}
