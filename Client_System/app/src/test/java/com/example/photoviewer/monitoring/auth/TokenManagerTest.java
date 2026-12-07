
package com.example.photoviewer.monitoring.auth;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.*;

/**
 * 관리자 인증 Token 관리 기능을 검증한다.
 */
public class TokenManagerTest {

    // 실제 인증 정보가 아닌 테스트 전용 Token
    private static final String TEST_TOKEN =
            "0123456789abcdef0123456789abcdef01234567";

    private static final String SECOND_TOKEN =
            "abcdef0123456789abcdef0123456789abcdef01";

    private TokenManager tokenManager;

    @Before
    public void setUp() {

        tokenManager = TokenManager.getInstance();

        // 이전 테스트의 Token이 영향을 주지 않도록 초기화
        tokenManager.clearToken();
    }

    @After
    public void tearDown() {

        tokenManager.clearToken();
    }

    // TM01. Singleton 객체 공유
    @Test
    public void getInstance_returnsSameInstance() {

        TokenManager first =
                TokenManager.getInstance();

        TokenManager second =
                TokenManager.getInstance();

        assertSame(first, second);
    }

    // TM02. 초기 인증 상태
    @Test
    public void initialState_hasNoToken() {

        assertNull(tokenManager.getToken());

        assertFalse(tokenManager.hasToken());
    }

    // TM03. 정상 Token 저장
    @Test
    public void saveToken_storesValidToken() {

        tokenManager.saveToken(TEST_TOKEN);

        assertEquals(
                TEST_TOKEN,
                tokenManager.getToken()
        );
    }

    // TM04. 인증 Token 존재 여부
    @Test
    public void hasToken_returnsTrueAfterSave() {

        tokenManager.saveToken(TEST_TOKEN);

        assertTrue(tokenManager.hasToken());
    }

    // TM05. 기존 Token 갱신
    @Test
    public void saveToken_replacesPreviousToken() {

        tokenManager.saveToken(TEST_TOKEN);

        tokenManager.saveToken(SECOND_TOKEN);

        assertEquals(
                SECOND_TOKEN,
                tokenManager.getToken()
        );
    }

    // TM06. 로그아웃 처리
    @Test
    public void clearToken_removesAuthentication() {

        tokenManager.saveToken(TEST_TOKEN);

        tokenManager.clearToken();

        assertNull(tokenManager.getToken());

        assertFalse(tokenManager.hasToken());
    }

    // TM07. null Token 차단
    @Test
    public void saveToken_rejectsNullToken() {

        assertThrows(
                IllegalArgumentException.class,
                () -> tokenManager.saveToken(null)
        );

        assertFalse(tokenManager.hasToken());
    }

    // TM08. 빈 Token 차단
    @Test
    public void saveToken_rejectsEmptyToken() {

        assertThrows(
                IllegalArgumentException.class,
                () -> tokenManager.saveToken("")
        );

        assertFalse(tokenManager.hasToken());
    }

    // TM09. 잘못된 형식 Token 차단
    @Test
    public void saveToken_rejectsInvalidToken() {

        assertThrows(
                IllegalArgumentException.class,
                () -> tokenManager.saveToken("invalid-token")
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> tokenManager.saveToken("g".repeat(40))
        );

        assertFalse(tokenManager.hasToken());
    }

    // TM10. 잘못된 Token 입력 시 기존 Token 보존
    @Test
    public void invalidToken_preservesExistingToken() {

        tokenManager.saveToken(TEST_TOKEN);

        assertThrows(
                IllegalArgumentException.class,
                () -> tokenManager.saveToken("invalid")
        );

        assertEquals(
                TEST_TOKEN,
                tokenManager.getToken()
        );
    }
}
