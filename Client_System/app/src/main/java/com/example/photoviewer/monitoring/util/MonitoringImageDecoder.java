package com.example.photoviewer.monitoring.util;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import com.example.photoviewer.monitoring.api.MonitoringConfig;

import java.io.IOException;

/**
 * Monitoring 증거 이미지 디코딩 유틸리티.
 *
 * 서버에서 다운로드한 이미지 데이터를 Bitmap으로 변환하고
 * 과도한 메모리 사용을 방지한다.
 *
 * 이미지 디코딩은 백그라운드 스레드에서 수행해야 한다.
 */
public final class MonitoringImageDecoder {

    // 화면 표시용 이미지의 최대 가로 또는 세로 크기
    public static final int MAX_DISPLAY_DIMENSION = 2048;

    private MonitoringImageDecoder() {
    }

    // ========================================
    // 1. 이미지 데이터 검증
    // ========================================

    public static void validateImageData(
            byte[] imageData
    ) throws IOException {

        if (imageData == null || imageData.length == 0) {

            throw new IOException(
                    "Image data is empty."
            );
        }

        if (imageData.length
                > MonitoringConfig.MAX_IMAGE_BYTES) {

            throw new IOException(
                    "Image data exceeds maximum size."
            );
        }
    }

    // ========================================
    // 2. 다운샘플링 비율 계산
    // ========================================

    /**
     * BitmapFactory에서 사용할 inSampleSize를 계산한다.
     *
     * 1, 2, 4, 8 등의 2의 거듭제곱 값을 사용한다.
     */
    public static int calculateInSampleSize(
            int width,
            int height,
            int maxDimension
    ) {

        if (width <= 0
                || height <= 0
                || maxDimension <= 0) {

            throw new IllegalArgumentException(
                    "Invalid image dimensions."
            );
        }

        int sampleSize = 1;

        long longestDimension =
                Math.max(width, height);

        while (
                (longestDimension + sampleSize - 1L)
                        / sampleSize > maxDimension
        ) {

            if (sampleSize > Integer.MAX_VALUE / 2) {

                throw new IllegalArgumentException(
                        "Image dimensions are too large."
                );
            }

            sampleSize *= 2;
        }

        return sampleSize;
    }

    // ========================================
    // 3. 이미지 디코딩
    // ========================================

    /**
     * 이미지 바이너리 데이터를 Bitmap으로 변환한다.
     */
    public static Bitmap decode(
            byte[] imageData
    ) throws IOException {

        return decode(
                imageData,
                MAX_DISPLAY_DIMENSION
        );
    }

    public static Bitmap decode(
            byte[] imageData,
            int maxDimension
    ) throws IOException {

        validateImageData(imageData);

        if (maxDimension <= 0
                || maxDimension > MAX_DISPLAY_DIMENSION) {

            throw new IllegalArgumentException(
                    "Invalid maximum display dimension."
            );
        }

        // ====================================
        // 3-1. 실제 Bitmap 생성 없이 크기 조회
        // ====================================

        BitmapFactory.Options boundsOptions =
                new BitmapFactory.Options();

        boundsOptions.inJustDecodeBounds = true;

        BitmapFactory.decodeByteArray(
                imageData,
                0,
                imageData.length,
                boundsOptions
        );

        int width = boundsOptions.outWidth;

        int height = boundsOptions.outHeight;

        if (width <= 0 || height <= 0) {

            throw new IOException(
                    "Invalid or corrupted image data."
            );
        }

        // ====================================
        // 3-2. 이미지 축소 비율 계산
        // ====================================

        int sampleSize =
                calculateInSampleSize(
                        width,
                        height,
                        maxDimension
                );

        // ====================================
        // 3-3. 실제 Bitmap 디코딩
        // ====================================

        BitmapFactory.Options decodeOptions =
                new BitmapFactory.Options();

        decodeOptions.inJustDecodeBounds = false;

        decodeOptions.inSampleSize = sampleSize;

        decodeOptions.inPreferredConfig =
                Bitmap.Config.ARGB_8888;

        Bitmap bitmap =
                BitmapFactory.decodeByteArray(
                        imageData,
                        0,
                        imageData.length,
                        decodeOptions
                );

        if (bitmap == null) {

            throw new IOException(
                    "Failed to decode image data."
            );
        }

        // ====================================
        // 3-4. 최종 크기 확인
        // ====================================

        if (bitmap.getWidth() > maxDimension
                || bitmap.getHeight() > maxDimension) {

            bitmap.recycle();

            throw new IOException(
                    "Decoded image exceeds display size."
            );
        }

        return bitmap;
    }
}
