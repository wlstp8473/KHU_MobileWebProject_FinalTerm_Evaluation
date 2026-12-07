
package com.example.photoviewer.monitoring.auth;

/**
 * Monitoring 관리자 인증 Token을 메모리에서 관리한다.
 *
 * Token을 파일, BuildConfig 또는 로그에 저장하지 않는다.
 * 앱 프로세스가 종료되면 다시 로그인해야 한다.
 */
public final class TokenManager {

    private static final TokenManager INSTANCE =
            new TokenManager();

    private String token;

    private TokenManager() {
    }

    /**
     * 앱 전체에서 공유하는 TokenManager 객체를 반환한다.
     */
    public static TokenManager getInstance() {
        return INSTANCE;
    }

    /**
     * 관리자 권한 검증이 완료된 Token을 저장한다.
     */
    public synchronized void saveToken(String token) {

        if (token == null
                || !token.matches("[0-9a-fA-F]{40}")) {

            throw new IllegalArgumentException(
                    "Invalid authentication token."
            );
        }

        this.token = token;
    }

    /**
     * 현재 인증 Token을 반환한다.
     *
     * 로그인하지 않은 경우 null을 반환한다.
     */
    public synchronized String getToken() {
        return token;
    }

    /**
     * 저장된 인증 Token의 존재 여부를 확인한다.
     *
     * 서버에서 Token이 여전히 유효한지는
     * 실제 API 요청을 통해 확인해야 한다.
     */
    public synchronized boolean hasToken() {
        return token != null;
    }

    /**
     * 로그아웃 또는 인증 실패 시 Token을 제거한다.
     */
    public synchronized void clearToken() {
        token = null;
    }
}
