import numpy as np


VISIBILITY_THRESHOLD = 0.5


KEY_LANDMARKS = [
    11, 12, 23, 24, 25, 26, 27, 28
]


FEATURE_NAMES = [
    "torso_2d",
    "torso_3d",
    "aspect_ratio",
    "left_knee",
    "right_knee",
    "left_hip",
    "right_hip",
    "visibility",
    "valid_joint_rate"
]


def calculate_angle(v1, v2):

    denominator = (
        np.linalg.norm(v1)
        * np.linalg.norm(v2)
    )

    if denominator < 1e-8:
        return float("nan")

    cosine = np.dot(v1, v2) / denominator
    cosine = np.clip(cosine, -1.0, 1.0)

    return float(
        np.degrees(np.arccos(cosine))
    )


def torso_angle(points):

    shoulder_center = (
        points[11] + points[12]
    ) / 2

    hip_center = (
        points[23] + points[24]
    ) / 2

    torso_vector = (
        shoulder_center - hip_center
    )

    vertical_vector = np.zeros(
        len(torso_vector)
    )

    vertical_vector[1] = 1.0

    angle = calculate_angle(
        torso_vector,
        vertical_vector
    )

    return min(angle, 180 - angle)


def joint_angle(points, a, b, c):

    v1 = points[a] - points[b]
    v2 = points[c] - points[b]

    return calculate_angle(v1, v2)


def extract_features(result, width, height):

    features = {
        name: float("nan")
        for name in FEATURE_NAMES
    }

    if not result.pose_landmarks:
        return features

    landmarks = result.pose_landmarks[0]

    points_2d = np.array([
        [p.x * width, p.y * height]
        for p in landmarks
    ])

    visibility = np.array([
        p.visibility
        if p.visibility is not None else 0.0
        for p in landmarks
    ])

    valid = (
        (visibility >= VISIBILITY_THRESHOLD)
        & np.all(np.isfinite(points_2d), axis=1)
    )

    # 주요 관절 가시성
    features["visibility"] = float(
        np.mean(visibility[KEY_LANDMARKS])
    )

    features["valid_joint_rate"] = float(
        np.mean(valid[KEY_LANDMARKS]) * 100
    )

    # 2D 몸통 기울기
    if all(valid[i] for i in [11, 12, 23, 24]):

        features["torso_2d"] = torso_angle(
            points_2d
        )

    # 관절 기반 Bounding Box 비율
    valid_points = points_2d[valid]

    if len(valid_points) >= 8:

        box_width = np.ptp(valid_points[:, 0])
        box_height = np.ptp(valid_points[:, 1])

        if box_height > 1e-8:

            features["aspect_ratio"] = (
                box_width / box_height
            )

    # 3D 좌표 확인
    if not result.pose_world_landmarks:
        return features

    world_landmarks = (
        result.pose_world_landmarks[0]
    )

    points_3d = np.array([
        [p.x, p.y, p.z]
        for p in world_landmarks
    ])

    valid_3d = (
        valid
        & np.all(np.isfinite(points_3d), axis=1)
    )

    # 3D 몸통 기울기
    if all(valid_3d[i] for i in [11, 12, 23, 24]):

        features["torso_3d"] = torso_angle(
            points_3d
        )

    # 왼쪽 무릎 각도
    if all(valid_3d[i] for i in [23, 25, 27]):

        features["left_knee"] = joint_angle(
            points_3d, 23, 25, 27
        )

    # 오른쪽 무릎 각도
    if all(valid_3d[i] for i in [24, 26, 28]):

        features["right_knee"] = joint_angle(
            points_3d, 24, 26, 28
        )

    # 왼쪽 골반 각도
    if all(valid_3d[i] for i in [11, 23, 25]):

        features["left_hip"] = joint_angle(
            points_3d, 11, 23, 25
        )

    # 오른쪽 골반 각도
    if all(valid_3d[i] for i in [12, 24, 26]):

        features["right_hip"] = joint_angle(
            points_3d, 12, 24, 26
        )

    return features
