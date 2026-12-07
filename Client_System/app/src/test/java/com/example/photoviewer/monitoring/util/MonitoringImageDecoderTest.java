package com.example.photoviewer.monitoring.util;

import com.example.photoviewer.monitoring.api.MonitoringConfig;

import org.junit.Test;

import java.io.IOException;

import static org.junit.Assert.assertEquals;

/**
 * 이미지 데이터 검증 및 다운샘플링 계산 테스트.
 *
 * 실제 Bitmap 디코딩은 Android Emulator에서 검증한다.
 */
public class MonitoringImageDecoderTest {

    // IM01. 정상 이미지 데이터 크기
    @Test
    public void validateImageData_acceptsNormalData()
            throws IOException {

        byte[] imageData = new byte[1024];

        MonitoringImageDecoder.validateImageData(
                imageData
        );
    }

    // IM02. null 데이터 차단
    @Test(expected = IOException.class)
    public void validateImageData_rejectsNull()
            throws IOException {

        MonitoringImageDecoder.validateImageData(
                null
        );
    }

    // IM03. 빈 이미지 데이터 차단
    @Test(expected = IOException.class)
    public void validateImageData_rejectsEmpty()
            throws IOException {

        MonitoringImageDecoder.validateImageData(
                new byte[0]
        );
    }

    // IM04. 최대 허용 용량
    @Test
    public void validateImageData_acceptsMaximumSize()
            throws IOException {

        byte[] imageData =
                new byte[
                        MonitoringConfig.MAX_IMAGE_BYTES
                        ];

        MonitoringImageDecoder.validateImageData(
                imageData
        );
    }

    // IM05. 최대 허용 용량 초과
    @Test(expected = IOException.class)
    public void validateImageData_rejectsOversizedData()
            throws IOException {

        byte[] imageData =
                new byte[
                        MonitoringConfig.MAX_IMAGE_BYTES + 1
                        ];

        MonitoringImageDecoder.validateImageData(
                imageData
        );
    }

    // IM06. 작은 이미지
    @Test
    public void calculateInSampleSize_preservesSmallImage() {

        assertEquals(
                1,
                MonitoringImageDecoder.calculateInSampleSize(
                        640,
                        480,
                        2048
                )
        );
    }

    // IM07. 최대 표시 해상도
    @Test
    public void calculateInSampleSize_preservesBoundaryImage() {

        assertEquals(
                1,
                MonitoringImageDecoder.calculateInSampleSize(
                        2048,
                        2048,
                        2048
                )
        );
    }

    // IM08. 4000 x 3000 이미지
    @Test
    public void calculateInSampleSize_downsamplesLargeImage() {

        assertEquals(
                2,
                MonitoringImageDecoder.calculateInSampleSize(
                        4000,
                        3000,
                        2048
                )
        );
    }

    // IM09. 8000 x 6000 이미지
    @Test
    public void calculateInSampleSize_downsamplesVeryLargeImage() {

        assertEquals(
                4,
                MonitoringImageDecoder.calculateInSampleSize(
                        8000,
                        6000,
                        2048
                )
        );
    }

    // IM10. 세로형 이미지
    @Test
    public void calculateInSampleSize_handlesPortraitImage() {

        assertEquals(
                2,
                MonitoringImageDecoder.calculateInSampleSize(
                        1080,
                        4000,
                        2048
                )
        );
    }

    // IM11. 잘못된 이미지 크기
    @Test(expected = IllegalArgumentException.class)
    public void calculateInSampleSize_rejectsInvalidDimensions() {

        MonitoringImageDecoder.calculateInSampleSize(
                0,
                480,
                2048
        );
    }

    // IM12. 잘못된 최대 표시 크기
    @Test(expected = IllegalArgumentException.class)
    public void calculateInSampleSize_rejectsInvalidLimit() {

        MonitoringImageDecoder.calculateInSampleSize(
                640,
                480,
                0
        );
    }
}
