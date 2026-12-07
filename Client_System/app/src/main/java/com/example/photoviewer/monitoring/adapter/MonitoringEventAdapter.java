package com.example.photoviewer.monitoring.adapter;

import android.content.Context;
import android.content.res.ColorStateList;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.core.view.ViewCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.example.photoviewer.R;
import com.example.photoviewer.monitoring.model.MonitoringEvent;
import com.example.photoviewer.monitoring.util.MonitoringDateFormatter;

import java.util.ArrayList;
import java.util.List;

/**
 * Monitoring 이벤트 목록을 표시하는 공통 RecyclerView Adapter.
 *
 * 관리자 대시보드와 전체 이벤트 목록에서 재사용한다.
 */
public final class MonitoringEventAdapter
        extends RecyclerView.Adapter<
        MonitoringEventAdapter.EventViewHolder> {

    /**
     * 이벤트 카드 클릭 시 호출되는 인터페이스.
     */
    public interface OnEventClickListener {

        void onEventClick(MonitoringEvent event);
    }

    private final List<MonitoringEvent> events =
            new ArrayList<>();

    private final OnEventClickListener listener;

    /**
     * Adapter 생성자.
     *
     * @param listener 이벤트 클릭 처리 객체
     */
    public MonitoringEventAdapter(
            OnEventClickListener listener
    ) {

        this.listener = listener;
    }

    // ========================================
    // 1. 이벤트 목록 관리
    // ========================================

    /**
     * 기존 이벤트 목록을 새로운 목록으로 교체한다.
     *
     * UI 스레드에서 호출해야 한다.
     */
    public void submitEvents(
            List<MonitoringEvent> newEvents
    ) {

        // 전달받은 목록의 외부 변경에 영향을 받지 않도록 복사
        List<MonitoringEvent> snapshot =
                newEvents == null
                        ? new ArrayList<>()
                        : new ArrayList<>(newEvents);

        events.clear();

        events.addAll(snapshot);

        notifyDataSetChanged();
    }

    /**
     * 현재 이벤트 목록을 비운다.
     */
    public void clearEvents() {

        events.clear();

        notifyDataSetChanged();
    }

    // ========================================
    // 2. RecyclerView ViewHolder 생성
    // ========================================

    @NonNull
    @Override
    public EventViewHolder onCreateViewHolder(
            @NonNull ViewGroup parent,
            int viewType
    ) {

        View view =
                LayoutInflater.from(parent.getContext())
                        .inflate(
                                R.layout.item_monitoring_event,
                                parent,
                                false
                        );

        return new EventViewHolder(view);
    }

    // ========================================
    // 3. 이벤트 데이터 연결
    // ========================================

    @Override
    public void onBindViewHolder(
            @NonNull EventViewHolder holder,
            int position
    ) {

        MonitoringEvent event =
                events.get(position);

        Context context =
                holder.itemView.getContext();

        // 이벤트 유형
        holder.typeText.setText(
                getEventTypeResId(event)
        );

        // 이벤트 발생 일시
        String formattedDate =
                MonitoringDateFormatter.formatDateTime(
                        event.occurredAt
                );

        holder.occurredAtText.setText(
                context.getString(
                        R.string.monitoring_occurred_at,
                        formattedDate
                )
        );

        // 이벤트 설명
        if (event.description == null
                || event.description.trim().isEmpty()) {

            holder.descriptionText.setText("");

            holder.descriptionText.setVisibility(
                    View.GONE
            );

        } else {

            holder.descriptionText.setText(
                    event.description
            );

            holder.descriptionText.setVisibility(
                    View.VISIBLE
            );
        }

        // 이벤트 상태 및 상태별 색상
        bindEventStatus(holder, event);

        // 클릭 리스너가 없는 화면에서는 클릭 비활성화
        holder.itemView.setClickable(
                listener != null
        );

        holder.itemView.setFocusable(
                listener != null
        );

        if (listener == null) {

            holder.itemView.setOnClickListener(null);

        } else {

            holder.itemView.setOnClickListener(view -> {

                int currentPosition =
                        holder.getBindingAdapterPosition();

                if (currentPosition
                        == RecyclerView.NO_POSITION) {

                    return;
                }

                MonitoringEvent selectedEvent =
                        events.get(currentPosition);

                listener.onEventClick(selectedEvent);
            });
        }
    }

    @Override
    public int getItemCount() {

        return events.size();
    }

    // ========================================
    // 4. 이벤트 유형 처리
    // ========================================

    private int getEventTypeResId(
            MonitoringEvent event
    ) {

        if (MonitoringEvent.TYPE_RESTRICTED_ENTRY
                .equals(event.eventType)) {

            return R.string
                    .monitoring_type_restricted_entry;
        }

        if (MonitoringEvent.TYPE_FALL_SUSPECTED
                .equals(event.eventType)) {

            return R.string
                    .monitoring_type_fall_suspected;
        }

        return R.string.monitoring_type_unknown;
    }

    // ========================================
    // 5. 이벤트 상태 및 색상 처리
    // ========================================

    private void bindEventStatus(
            EventViewHolder holder,
            MonitoringEvent event
    ) {

        Context context =
                holder.itemView.getContext();

        int statusTextResId;
        int textColorResId;
        int backgroundColorResId;

        if (MonitoringEvent.STATUS_CONFIRMED
                .equals(event.status)) {

            statusTextResId =
                    R.string.monitoring_status_confirmed;

            textColorResId =
                    R.color.monitoring_success;

            backgroundColorResId =
                    R.color.monitoring_success_light;

        } else if (MonitoringEvent.STATUS_UNCONFIRMED
                .equals(event.status)) {

            statusTextResId =
                    R.string.monitoring_status_unconfirmed;

            textColorResId =
                    R.color.monitoring_text_primary;

            backgroundColorResId =
                    R.color.monitoring_warning_light;

        } else {

            statusTextResId =
                    R.string.monitoring_status_unknown;

            textColorResId =
                    R.color.monitoring_text_secondary;

            backgroundColorResId =
                    R.color.monitoring_background;
        }

        holder.statusText.setText(
                statusTextResId
        );

        holder.statusText.setTextColor(
                ContextCompat.getColor(
                        context,
                        textColorResId
                )
        );

        ViewCompat.setBackgroundTintList(
                holder.statusText,
                ColorStateList.valueOf(
                        ContextCompat.getColor(
                                context,
                                backgroundColorResId
                        )
                )
        );
    }

    // ========================================
    // 6. ViewHolder
    // ========================================

    static final class EventViewHolder
            extends RecyclerView.ViewHolder {

        private final TextView typeText;
        private final TextView statusText;
        private final TextView occurredAtText;
        private final TextView descriptionText;

        EventViewHolder(@NonNull View itemView) {

            super(itemView);

            typeText = itemView.findViewById(
                    R.id.monitoring_event_type
            );

            statusText = itemView.findViewById(
                    R.id.monitoring_event_status
            );

            occurredAtText = itemView.findViewById(
                    R.id.monitoring_event_occurred_at
            );

            descriptionText = itemView.findViewById(
                    R.id.monitoring_event_description
            );
        }
    }
}
