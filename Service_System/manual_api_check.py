
"""
Image Blog API 수동 테스트 스크립트.

Django 자동화 테스트와 별도로 실행한다.
실행 시 실제 서버에 게시글 생성 요청을 전송한다.
"""

import os


def main():

    token = os.environ.get("BLOG_API_TOKEN")

    if not token:
        raise SystemExit(
            "BLOG_API_TOKEN environment variable is required."
        )

    import requests

    url = "http://127.0.0.1:8000/api_root/Post/"

    headers = {
        "Authorization": f"Token {token}"
    }

    data = {
        "author": 1,
        "title": "python requests test",
        "text": "created by Python requests",
        "created_date": "2026-09-22T19:40:00+09:00",
        "published_date": "2026-09-22T19:40:00+09:00",
    }

    response = requests.post(
        url,
        headers=headers,
        data=data,
        timeout=10
    )

    print("status code:", response.status_code)
    print("response:", response.text)

    response.raise_for_status()


if __name__ == "__main__":
    main()
