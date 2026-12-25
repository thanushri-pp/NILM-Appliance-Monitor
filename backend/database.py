from pathlib import Path
from datetime import datetime

from sqlalchemy import (
    create_engine,
    Column,
    Integer,
    String,
    Float,
    DateTime,
    ForeignKey,
    inspect,
    text
)

from sqlalchemy.orm import declarative_base, sessionmaker


# DATABASE LOCATION
BASE_DIR = Path(__file__).resolve().parent

DATABASE_URL = f"sqlite:///{(BASE_DIR / 'nilm.db').as_posix()}"

engine = create_engine(
    DATABASE_URL,
    connect_args={"check_same_thread": False}
)

SessionLocal = sessionmaker(
    autocommit=False,
    autoflush=False,
    bind=engine
)

Base = declarative_base()


# APPLIANCES
class Appliance(Base):
    __tablename__ = "appliances"

    id = Column(Integer, primary_key=True, index=True)
    name = Column(String, nullable=False)
    appliance_type = Column(String)
    status = Column(String, default="Unknown")


# ACTUAL APPLIANCE SENSOR READINGS
class SensorReading(Base):
    __tablename__ = "sensor_readings"

    id = Column(Integer, primary_key=True, index=True)
    appliance_id = Column(Integer, ForeignKey("appliances.id"))
    power = Column(Float)
    voltage = Column(Float)
    current = Column(Float)
    timestamp = Column(DateTime, default=datetime.utcnow)


# HOUSEHOLD AGGREGATE MAINS READINGS
class MainsReading(Base):
    __tablename__ = "mains_readings"

    id = Column(Integer, primary_key=True, index=True)
    batch_id = Column(String, index=True)
    power = Column(Float, nullable=False)
    timestamp = Column(DateTime, default=datetime.utcnow)


# ML PREDICTIONS
class Prediction(Base):
    __tablename__ = "predictions"

    id = Column(Integer, primary_key=True, index=True)
    appliance_id = Column(Integer, ForeignKey("appliances.id"))
    prediction = Column(String)
    estimated_power = Column(Float)
    on_probability = Column(Float)
    timestamp = Column(DateTime, default=datetime.utcnow)


# APPLIANCE HEALTH ALERTS
class HealthAlert(Base):
    __tablename__ = "health_alerts"

    id = Column(Integer, primary_key=True, index=True)
    appliance_id = Column(Integer, ForeignKey("appliances.id"))
    message = Column(String)
    severity = Column(String)
    timestamp = Column(DateTime, default=datetime.utcnow)


# CREATE TABLES
Base.metadata.create_all(bind=engine)


# SAFELY ADD PROBABILITY COLUMN TO EXISTING DATABASE
inspector = inspect(engine)

columns = [
    column["name"]
    for column in inspector.get_columns("predictions")
]

if "on_probability" not in columns:
    with engine.begin() as connection:
        connection.execute(
            text(
                "ALTER TABLE predictions "
                "ADD COLUMN on_probability FLOAT"
            )
        )


print("NILM database initialized successfully!")