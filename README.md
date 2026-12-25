# NILM – Intelligent Appliance Health Monitoring System

An IoT and Machine Learning-based Android application that monitors electrical appliance usage using Non-Intrusive Load Monitoring (NILM).

## 📌 Project Overview

The NILM Appliance Health Monitoring System aims to monitor appliance power consumption, identify appliance operating states, and detect unusual power usage patterns.

The system combines IoT, Machine Learning, a Python backend, and an Android application to provide users with appliance monitoring and insights.

## ✨ Features

- **Real-Time Monitoring:** Displays incoming power readings from the ESP32.
- **Appliance Prediction:** Uses a Machine Learning model to predict washing machine ON/OFF status.
- **Power Estimation:** Estimates appliance power consumption.
- **Reports & Analytics:** Displays daily, weekly, and monthly usage insights.
- **Health Monitoring:** Identifies unusual power consumption patterns.
- **AI Assistant:** Provides an AI-powered chat interface for appliance-related queries.
- **Repair Services:** Helps users find nearby appliance repair services.

## 🛠️ Technologies Used

| Component | Technology |
|---|---|
| Mobile Application | Android, Kotlin, Jetpack Compose |
| Backend | Python, FastAPI |
| Database | SQLite |
| Machine Learning | Scikit-learn |
| AI Assistant | Groq API |
| IoT Hardware | ESP32 |
| Communication | HTTP, Wi-Fi |

## 🏗️ System Architecture

1. ESP32 collects and sends power readings through Wi-Fi.
2. FastAPI receives and processes the readings.
3. The Machine Learning model predicts appliance operating status and estimates power consumption.
4. SQLite stores readings and prediction data.
5. The Android application communicates with the backend and displays monitoring results, reports, and alerts.

## 📱 Application Modules

- Home – Overview of appliance status and power consumption.
- Devices – Appliance monitoring and ML predictions.
- Reports – Power usage history and analytics.
- Health – Unusual power consumption alerts.
- AI Assistant – AI-based user interaction.
- Profile – User information and application settings.

## 📂 Project Structure

```text
NILM-Android-App/
│
├── app/                 # Android application
├── backend/             # FastAPI backend
├── ml/                  # Machine Learning prediction code
├── gradle/              # Gradle configuration
├── build.gradle.kts
├── settings.gradle.kts
└── README.md
```

## 🚀 Setup Instructions

### 1. Clone the Repository

```bash
git clone https://github.com/thanushri-pp/NILM-Android-App.git
```

### 2. Backend Setup

Navigate to the backend folder:

```bash
cd backend
```

Create and activate a virtual environment:

```bash
python -m venv venv
```

Install dependencies:

```bash
pip install -r requirements.txt
```

Create a `.env` file in the backend folder:

```env
GROQ_API_KEY=your_groq_api_key
```

Start the backend:

```bash
python -m uvicorn main:app --reload --host 0.0.0.0 --port 8000
```

Backend API documentation:

```text
http://127.0.0.1:8000/docs
```

### 3. Android Application Setup

1. Open the project in Android Studio.
2. Allow Gradle synchronization to complete.
3. Update the backend IP address in the Android application configuration.
4. Connect your Android device and laptop to the same Wi-Fi network.
5. Run the application.

## 🔮 Future Enhancements

- Integration with physical voltage and current sensors.
- Support for multiple household appliances.
- Improved appliance fault detection.
- Cloud-based data storage.
- Advanced energy consumption forecasting.
- Enhanced ML models for appliance identification.

## 👩‍💻 Project Information

**Project:** NILM-Based Intelligent Appliance Health Monitoring Using IoT Sensors, Machine Learning and Mobile Application

**Domain:** Internet of Things, Machine Learning, Android Development

**Developed as:** Academic Project – BE Computer Science and Engineering

---

⭐ If you find this project interesting, consider giving the repository a star!
