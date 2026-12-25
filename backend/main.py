import os
import sys
import uuid
import math
import statistics

from pathlib import Path
from datetime import datetime, timedelta
from typing import List

from fastapi import FastAPI, HTTPException
from fastapi.middleware.cors import CORSMiddleware
from pydantic import BaseModel, Field
from dotenv import load_dotenv
from groq import Groq

from database import (
    SessionLocal,
    Appliance,
    MainsReading,
    Prediction,
    HealthAlert
)


# --------------------------------
# BACKEND CONFIGURATION
# --------------------------------

BASE_DIR = Path(__file__).resolve().parent

load_dotenv(BASE_DIR / ".env")

API_KEY = os.getenv("GROQ_API_KEY")

if not API_KEY:
    raise RuntimeError("GROQ_API_KEY not found. Check backend/.env")

client = Groq(api_key=API_KEY)


# --------------------------------
# ML MODEL IMPORT
# --------------------------------

PROJECT_DIR = BASE_DIR.parent
ML_DIR = PROJECT_DIR / "ml"

sys.path.insert(0, str(ML_DIR))

from nilm_predictor import predict_washing_machine


# --------------------------------
# FASTAPI APPLICATION
# --------------------------------

app = FastAPI(
    title="NILM Appliance Health API",
    description="NILM Backend, AI Assistant and ML Prediction",
    version="4.1"
)

app.add_middleware(
    CORSMiddleware,
    allow_origins=["*"],
    allow_credentials=False,
    allow_methods=["*"],
    allow_headers=["*"],
)


# --------------------------------
# REQUEST MODELS
# --------------------------------

class ChatMessage(BaseModel):
    role: str
    content: str


class ChatRequest(BaseModel):
    message: str
    history: List[ChatMessage] = Field(default_factory=list)


class WashingMachineRequest(BaseModel):
    mains_history: List[float] = Field(
        ...,
        min_length=20,
        description="At least 20 consecutive mains power readings in watts"
    )


# ESP32 READING REQUEST
class ESP32Reading(BaseModel):
    power: float = Field(
        ...,
        ge=0,
        description="Simulated power reading in watts"
    )


# --------------------------------
# RULE-BASED POWER ANOMALY CHECK
# --------------------------------

def detect_power_anomaly(readings: List[float]):

    values = [float(value) for value in readings]

    if len(values) < 20:
        raise ValueError(
            "At least 20 readings are required for anomaly detection."
        )

    if any(not math.isfinite(value) or value < 0 for value in values):
        raise ValueError(
            "Power readings must be finite, non-negative numbers."
        )

    baseline_values = values[:-1]
    latest = values[-1]

    baseline = float(statistics.median(baseline_values))
    deviations = [abs(value - baseline) for value in baseline_values]
    mad = float(statistics.median(deviations))

    robust_spread = 1.4826 * mad

    warning_limit = baseline + max(
        3.0 * robust_spread,
        baseline * 0.75,
        150.0
    )

    critical_limit = baseline + max(
        6.0 * robust_spread,
        baseline * 1.50,
        300.0
    )

    if latest >= critical_limit:
        severity = "Critical"
        status = "Critical"

        message = (
            f"Latest household power reading ({latest:.2f} W) is unusually "
            f"high compared with the recent baseline ({baseline:.2f} W)."
        )

    elif latest >= warning_limit:
        severity = "Warning"
        status = "Warning"

        message = (
            f"Latest household power reading ({latest:.2f} W) is above the "
            f"recent baseline ({baseline:.2f} W)."
        )

    else:
        severity = "Normal"
        status = "Normal"

        message = (
            "No unusual power increase was detected in the submitted readings."
        )

    return {
        "status": status,
        "severity": severity,
        "message": message,
        "latest_power_watts": round(latest, 2),
        "baseline_power_watts": round(baseline, 2),
        "warning_limit_watts": round(warning_limit, 2),
        "critical_limit_watts": round(critical_limit, 2),
        "method": "Median and median absolute deviation (MAD)",
        "note": (
            "This checks unusual household mains power patterns. "
            "It does not confirm an appliance fault."
        )
    }


# --------------------------------
# HOME API
# --------------------------------

@app.get("/")
def home():

    return {
        "status": "running",
        "message": "NILM backend is working!"
    }


# --------------------------------
# HEALTH API
# --------------------------------

@app.get("/api/health/")
def health():

    return {
        "status": "healthy"
    }


# --------------------------------
# ESP32 POWER READING API
# --------------------------------

@app.post("/api/esp32/reading")
def receive_esp32_reading(request: ESP32Reading):

    db = SessionLocal()

    try:

        power = float(request.power)

        if not math.isfinite(power) or power < 0:
            raise HTTPException(
                status_code=400,
                detail="Power must be a valid non-negative number."
            )

        reading = MainsReading(
            batch_id="esp32_simulated",
            power=power
        )

        db.add(reading)
        db.commit()
        db.refresh(reading)

        print(
            f"ESP32 simulated reading received: {power:.2f} W"
        )

        return {
            "status": "success",
            "message": "ESP32 reading received and saved successfully.",
            "source": "ESP32 simulated data",
            "power": reading.power,
            "timestamp": reading.timestamp.isoformat()
        }

    except HTTPException:
        db.rollback()
        raise

    except Exception as error:

        db.rollback()

        print("ESP32 Reading Error:", repr(error))

        raise HTTPException(
            status_code=500,
            detail="Unable to save ESP32 reading."
        )

    finally:
        db.close()


# --------------------------------
# WASHING MACHINE ML PREDICTION
# --------------------------------

@app.post("/api/appliance/washing-machine/predict")
def washing_machine_prediction(request: WashingMachineRequest):

    db = SessionLocal()

    try:

        result = predict_washing_machine(request.mains_history)

        anomaly = detect_power_anomaly(request.mains_history)

        appliance = db.query(Appliance).filter(
            Appliance.name == "Washing Machine"
        ).first()

        if not appliance:

            appliance = Appliance(
                name="Washing Machine",
                appliance_type="Electrical Appliance"
            )

            db.add(appliance)
            db.flush()

        appliance.status = result["status"]

        batch_id = uuid.uuid4().hex

        for reading in request.mains_history:

            db.add(
                MainsReading(
                    batch_id=batch_id,
                    power=reading
                )
            )

        prediction_record = Prediction(
            appliance_id=appliance.id,
            prediction=result["status"],
            estimated_power=result["estimated_power_watts"],
            on_probability=result["on_probability"]
        )

        db.add(prediction_record)

        if anomaly["severity"] in ("Warning", "Critical"):

            db.add(
                HealthAlert(
                    appliance_id=appliance.id,
                    message=anomaly["message"],
                    severity=anomaly["severity"]
                )
            )

        db.commit()

        return {
            "status": "success",
            "appliance": "Washing Machine",
            "prediction": result,
            "anomaly": anomaly,
            "database": "saved successfully"
        }

    except ValueError as error:

        db.rollback()

        raise HTTPException(
            status_code=400,
            detail=str(error)
        )

    except Exception as error:

        db.rollback()

        print("Prediction/Database Error:", repr(error))

        raise HTTPException(
            status_code=500,
            detail="Prediction or database storage failed."
        )

    finally:
        db.close()


# --------------------------------
# APPLIANCE HEALTH ALERTS API
# --------------------------------

@app.get("/api/health/alerts")
def get_health_alerts(limit: int = 30):

    if limit < 1 or limit > 100:

        raise HTTPException(
            status_code=400,
            detail="Limit must be between 1 and 100."
        )

    db = SessionLocal()

    try:

        alerts = db.query(HealthAlert).order_by(
            HealthAlert.timestamp.desc()
        ).limit(limit).all()

        latest_readings = db.query(MainsReading).order_by(
            MainsReading.timestamp.desc()
        ).limit(20).all()

        latest_readings.reverse()

        current_assessment = (
            detect_power_anomaly([row.power for row in latest_readings])
            if len(latest_readings) >= 20 else None
        )

        return {
            "status": "success",

            "current_status": (
                current_assessment["status"]
                if current_assessment else "No data"
            ),

            "latest_power_watts": (
                current_assessment["latest_power_watts"]
                if current_assessment else None
            ),

            "current_assessment": current_assessment,

            "total_alerts": db.query(HealthAlert).count(),

            "alerts": [
                {
                    "id": alert.id,
                    "appliance_id": alert.appliance_id,
                    "appliance": "Washing Machine",
                    "message": alert.message,
                    "severity": alert.severity,
                    "timestamp": (
                        alert.timestamp.isoformat()
                        if alert.timestamp else ""
                    )
                }
                for alert in alerts
            ],

            "note": (
                "Alerts are generated from submitted mains readings. "
                "No alert means no abnormal pattern has been stored; "
                "it does not prove that every appliance is fault-free."
            )
        }

    except Exception as error:

        print("Health Alerts API Error:", repr(error))

        raise HTTPException(
            status_code=500,
            detail="Unable to fetch health alerts."
        )

    finally:
        db.close()


# --------------------------------
# REPORTS SUMMARY API
# --------------------------------

@app.get("/api/reports/summary")
def reports_summary():

    db = SessionLocal()

    try:

        appliance_count = db.query(Appliance).count()
        reading_count = db.query(MainsReading).count()
        prediction_count = db.query(Prediction).count()

        latest = db.query(Prediction).order_by(
            Prediction.timestamp.desc()
        ).first()

        readings = db.query(MainsReading).order_by(
            MainsReading.timestamp.desc()
        ).limit(20).all()

        return {
            "status": "success",

            "total_appliances": appliance_count,
            "total_readings": reading_count,
            "total_predictions": prediction_count,

            "latest_prediction": {
                "prediction": latest.prediction,
                "estimated_power": latest.estimated_power,
                "on_probability": latest.on_probability,
                "timestamp": latest.timestamp
            } if latest else None,

            "recent_readings": [
                {
                    "power": r.power,
                    "timestamp": r.timestamp,
                    "source": (
                        "ESP32 simulated"
                        if r.batch_id == "esp32_simulated"
                        else "Submitted mains data"
                    )
                }
                for r in reversed(readings)
            ]
        }

    except Exception as error:

        print("Reports API Error:", repr(error))

        raise HTTPException(
            status_code=500,
            detail="Unable to fetch report data."
        )

    finally:
        db.close()


# --------------------------------
# DAILY / WEEKLY / MONTHLY ANALYTICS
# --------------------------------

@app.get("/api/reports/analytics")
def reports_analytics(period: str = "daily"):

    db = SessionLocal()

    try:

        now = datetime.utcnow()

        periods = {
            "daily": timedelta(days=1),
            "weekly": timedelta(days=7),
            "monthly": timedelta(days=30)
        }

        if period not in periods:

            raise HTTPException(
                status_code=400,
                detail="Invalid period. Use daily, weekly or monthly."
            )

        start_time = now - periods[period]

        readings = db.query(MainsReading).filter(
            MainsReading.timestamp >= start_time
        ).order_by(
            MainsReading.timestamp.asc()
        ).all()

        predictions = db.query(Prediction).filter(
            Prediction.timestamp >= start_time
        ).order_by(
            Prediction.timestamp.desc()
        ).all()

        values = [r.power for r in readings]

        average_power = (
            round(sum(values) / len(values), 2)
            if values else 0
        )

        maximum_power = max(values) if values else 0

        return {
            "status": "success",
            "period": period,
            "total_readings": len(readings),
            "total_predictions": len(predictions),
            "average_power": average_power,
            "maximum_power": maximum_power,

            "readings": [
                {
                    "power": r.power,
                    "timestamp": r.timestamp
                }
                for r in readings
            ],

            "predictions": [
                {
                    "prediction": p.prediction,
                    "estimated_power": p.estimated_power,
                    "on_probability": p.on_probability,
                    "timestamp": p.timestamp
                }
                for p in predictions
            ]
        }

    except HTTPException:
        raise

    except Exception as error:

        print("Analytics API Error:", repr(error))

        raise HTTPException(
            status_code=500,
            detail="Unable to fetch analytics data."
        )

    finally:
        db.close()


# --------------------------------
# GROQ AI ASSISTANT
# --------------------------------

@app.post("/api/chat/")
def chat(request: ChatRequest):

    if not request.message.strip():

        raise HTTPException(
            status_code=400,
            detail="Message cannot be empty"
        )

    messages = [
        {
            "role": "system",
            "content": """
You are the AI assistant inside a NILM Smart Appliance
Health Monitoring application.

Your responsibilities:

- Explain electricity consumption and energy efficiency.
- Help users understand appliance health.
- Explain abnormal appliance behaviour.
- Suggest energy-saving practices.
- Help troubleshoot common appliance problems.
- Answer questions about NILM and smart energy monitoring.

Be friendly, clear, practical and conversational.

IMPORTANT:

Never invent appliance readings, energy consumption,
faults, sensor values or health reports.

If actual device data is unavailable, clearly tell the
user that live readings are not connected yet.

Never pretend that you have detected a fault when
no actual monitoring data has been provided.
"""
        }
    ]

    for item in request.history[-10:]:

        if item.role in ["user", "assistant"]:

            messages.append({
                "role": item.role,
                "content": item.content
            })

    messages.append({
        "role": "user",
        "content": request.message
    })

    try:

        response = client.chat.completions.create(
            model="openai/gpt-oss-20b",
            messages=messages,
            temperature=0.7,
            max_completion_tokens=1000
        )

        reply = response.choices[0].message.content

        if not reply:
            raise ValueError("Groq returned an empty response.")

        return {
            "reply": reply,
            "status": "success"
        }

    except Exception as error:

        print("Groq API Error:", repr(error))

        raise HTTPException(
            status_code=500,
            detail="AI service is temporarily unavailable."
        )