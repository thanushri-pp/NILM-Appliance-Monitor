from pathlib import Path

import joblib
import numpy as np
import pandas as pd


MODEL_DIR = Path(__file__).resolve().parent / "models"

# Load smaller models first
feature_names = joblib.load(
    MODEL_DIR / "washing_machine_features.pkl"
)

classifier_package = joblib.load(
    MODEL_DIR / "washing_machine_classifier.pkl"
)

status_model = classifier_package["model"]
threshold = classifier_package["threshold"]

# Large model is loaded only when required
power_model = None


def get_power_model():
    global power_model

    if power_model is None:
        power_model = joblib.load(
            MODEL_DIR / "washing_machine_extra_trees.pkl",
            mmap_mode="r"
        )

    return power_model


def predict_washing_machine(mains_history):

    power = pd.Series(mains_history, dtype=float)

    if len(power) < 20:
        raise ValueError("At least 20 readings are required.")

    if not np.isfinite(power).all():
        raise ValueError("Readings must contain valid numbers.")

    if (power < 0).any():
        raise ValueError("Readings cannot be negative.")

    if (power.tail(20) == 0).all():
        return {
            "status": "OFF",
            "estimated_power_watts": 0.0,
            "on_probability": 0.0
        }

    features = pd.DataFrame({
        "mains_rolling_20": [power.tail(20).mean()],
        "rolling_std": [power.tail(5).std(ddof=1)],
        "mains_lag_3": [power.iloc[-4]],
        "total_mains_power": [power.iloc[-1]],
        "mains_lag_4": [power.iloc[-5]],
        "mains_rolling_10": [power.tail(10).mean()]
    })

    features = features[feature_names]

    on_probability = status_model.predict_proba(
        features
    )[0][list(status_model.classes_).index(1)]

    if on_probability >= threshold:
        model = get_power_model()
        estimated_power = model.predict(features)[0]
        estimated_power = max(0, estimated_power)
        status = "ON"
    else:
        estimated_power = 0
        status = "OFF"

    return {
        "status": status,
        "estimated_power_watts": round(float(estimated_power), 2),
        "on_probability": round(float(on_probability), 3)
    }