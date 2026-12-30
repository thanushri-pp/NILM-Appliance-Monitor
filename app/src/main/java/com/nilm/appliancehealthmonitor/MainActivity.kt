package com.nilm.appliancehealthmonitor

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

// --------------------------------------------------
// APP COLOURS
// --------------------------------------------------

private val Background = Color(0xFFFAFBFF)
private val Blue = Color(0xFF5278E8)
private val Mint = Color(0xFF63CBB0)
private val Lavender = Color(0xFFA995E8)
private val Peach = Color(0xFFFFB98A)
private val DarkText = Color(0xFF303B50)
private val GreyText = Color(0xFF929BAD)

// --------------------------------------------------
// BACKEND ADDRESSES
// --------------------------------------------------
private const val CHAT_API_URL = "http://192.168.120.225:8000/api/chat/"
private const val ML_API_URL = "http://192.168.120.225:8000/api/appliance/washing-machine/predict"
private const val REPORTS_API_URL = "http://192.168.120.225:8000/api/reports/summary"
private const val ANALYTICS_API_URL = "http://192.168.120.225:8000/api/reports/analytics"
private const val HEALTH_ALERTS_API_URL = "http://192.168.120.225:8000/api/health/alerts"

// --------------------------------------------------
// NETWORK HELPER
// --------------------------------------------------

private fun apiRequest(
    url: String,
    method: String = "GET",
    body: String? = null,
    timeout: Int = 30000
): JSONObject {

    val connection = URL(url).openConnection() as HttpURLConnection

    try {
        connection.requestMethod = method
        connection.connectTimeout = 15000
        connection.readTimeout = timeout

        if (body != null) {
            connection.doOutput = true
            connection.setRequestProperty(
                "Content-Type",
                "application/json"
            )

            connection.outputStream.use {
                it.write(body.toByteArray(Charsets.UTF_8))
            }
        }

        val code = connection.responseCode

        val stream = if (code in 200..299) {
            connection.inputStream
        } else {
            connection.errorStream
        }

        val response = stream?.bufferedReader()?.use {
            it.readText()
        } ?: ""

        if (code !in 200..299) {
            throw Exception("Server error $code: $response")
        }

        return JSONObject(response)

    } finally {
        connection.disconnect()
    }
}

// --------------------------------------------------
// MAIN ACTIVITY
// --------------------------------------------------

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            MaterialTheme(
                colorScheme = lightColorScheme(
                    primary = Blue,
                    secondary = Mint,
                    background = Background,
                    surface = Color.White
                )
            ) {
                NILMApp()
            }
        }
    }
}

// --------------------------------------------------
// MAIN APP
// --------------------------------------------------

@Composable
fun NILMApp() {

    var selectedTab by remember {
        mutableIntStateOf(0)
    }

    val tabs = listOf(
        "Home",
        "Devices",
        "Reports",
        "Health",
        "AI",
        "Profile"
    )

    Scaffold(
        containerColor = Background,
        bottomBar = {

            NavigationBar(
                containerColor = Color.White,
                tonalElevation = 5.dp
            ) {

                tabs.forEachIndexed { index, title ->

                    NavigationBarItem(
                        selected = selectedTab == index,
                        onClick = {
                            selectedTab = index
                        },
                        icon = {
                            Text(
                                listOf(
                                    "⌂", "▦", "▤",
                                    "♡", "✦", "◉"
                                )[index],
                                fontSize = 20.sp
                            )
                        },
                        label = {
                            Text(title, fontSize = 10.sp)
                        },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = Blue,
                            selectedTextColor = Blue,
                            indicatorColor = Color(0xFFEAF0FF),
                            unselectedIconColor = GreyText,
                            unselectedTextColor = GreyText
                        )
                    )
                }
            }
        }
    ) { padding ->

        Box(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .background(Background)
        ) {

            when (selectedTab) {
                0 -> HomeScreen()
                1 -> AppliancesScreen()
                2 -> ReportsScreen()
                3 -> HealthScreen()
                4 -> AIAssistantScreen()
                5 -> ProfileScreen()
            }
        }
    }
}

// --------------------------------------------------
// HEADER
// --------------------------------------------------

@Composable
fun AppHeader(
    title: String,
    subtitle: String
) {

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(22.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {

        Column(Modifier.weight(1f)) {

            Text(
                title,
                fontSize = 25.sp,
                fontWeight = FontWeight.Bold,
                color = DarkText
            )

            Spacer(Modifier.height(5.dp))

            Text(
                subtitle,
                fontSize = 13.sp,
                color = GreyText
            )
        }

        Surface(
            shape = RoundedCornerShape(15.dp),
            color = Color(0xFFEAF0FF)
        ) {
            Text(
                "⚡",
                Modifier.padding(12.dp),
                fontSize = 23.sp
            )
        }
    }
}

// --------------------------------------------------
// HOME DATA
// --------------------------------------------------

data class HomeData(
    val appliances: Int,
    val readings: Int,
    val predictions: Int,
    val latestPower: Double,
    val latestPrediction: String,
    val healthStatus: String,
    val source: String,
    val timestamp: String
)

// --------------------------------------------------
// HOME SCREEN
// --------------------------------------------------

@Composable
fun HomeScreen() {

    var homeData by remember {
        mutableStateOf<HomeData?>(null)
    }

    var error by remember {
        mutableStateOf("")
    }

    var loading by remember {
        mutableStateOf(false)
    }

    val handler = remember {
        Handler(Looper.getMainLooper())
    }

    fun loadHome() {

        if (loading) return

        loading = true
        error = ""

        thread {

            var result: HomeData? = null
            var failure = ""

            try {

                val summary = apiRequest(REPORTS_API_URL)
                val health = apiRequest(HEALTH_ALERTS_API_URL)

                val latest = summary.optJSONObject(
                    "latest_prediction"
                )

                val recentReadings =
                    summary.optJSONArray("recent_readings")

                val latestReading =
                    recentReadings?.optJSONObject(0)

                result = HomeData(
                    appliances = summary.optInt("total_appliances"),
                    readings = summary.optInt("total_readings"),
                    predictions = summary.optInt("total_predictions"),

                    latestPower = latestReading?.optDouble(
                        "power",
                        0.0
                    ) ?: health.optDouble(
                        "latest_power_watts",
                        0.0
                    ),

                    latestPrediction = latest?.optString(
                        "prediction",
                        "No prediction"
                    ) ?: "No prediction",

                    healthStatus = health.optString(
                        "current_status",
                        health.optJSONObject("current_assessment")
                            ?.optString("status", "No data")
                            ?: "No data"
                    ),

                    source = latestReading?.optString(
                        "source",
                        "Backend"
                    ) ?: "No reading",

                    timestamp = latestReading?.optString(
                        "timestamp",
                        ""
                    ) ?: ""
                )

            } catch (e: Exception) {
                failure = e.message ?: "Unable to connect to backend."
            }

            handler.post {
                homeData = result
                error = failure
                loading = false
            }
        }
    }

    LaunchedEffect(Unit) {

        while (true) {
            loadHome()
            kotlinx.coroutines.delay(3000)
        }
    }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {

        item {

            AppHeader(
                "Hello there! 👋",
                "Here's your energy overview"
            )

            Card(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                shape = RoundedCornerShape(25.dp),
                colors = CardDefaults.cardColors(
                    containerColor = Color(0xFFEAF0FF)
                )
            ) {

                Column(Modifier.padding(22.dp)) {

                    Text(
                        "LATEST HOUSEHOLD POWER",
                        color = Blue,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )

                    Spacer(Modifier.height(12.dp))

                    Text(
                        homeData?.let {
                            "%.2f W".format(it.latestPower)
                        } ?: "--",
                        fontSize = 36.sp,
                        fontWeight = FontWeight.Bold,
                        color = DarkText
                    )

                    Text(
                        if (homeData != null) {
                            "Latest ESP32 submitted power reading"
                        } else {
                            "Waiting for backend data"
                        },
                        color = GreyText,
                        fontSize = 12.sp
                    )

                    Spacer(Modifier.height(10.dp))

                    Text(
                        "Source: ${homeData?.source ?: "Waiting..."}",
                        color = Blue,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )

                    if (!homeData?.timestamp.isNullOrBlank()) {

                        Text(
                            "Updated: ${
                                homeData?.timestamp?.replace("T", " ")
                            }",
                            color = GreyText,
                            fontSize = 10.sp
                        )
                    }

                    Spacer(Modifier.height(20.dp))

                    HorizontalDivider(
                        color = Color(0xFFD8E2FF)
                    )

                    Spacer(Modifier.height(16.dp))

                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {

                        SmallMetric(
                            "Readings",
                            "${homeData?.readings ?: "--"}"
                        )

                        SmallMetric(
                            "Devices",
                            "${homeData?.appliances ?: "--"}"
                        )

                        SmallMetric(
                            "Predictions",
                            "${homeData?.predictions ?: "--"}"
                        )
                    }
                }
            }

            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.End
            ) {

                TextButton(
                    onClick = { loadHome() },
                    enabled = !loading
                ) {
                    Text("↻ Refresh")
                }
            }

            if (loading && homeData == null) {
                CircularProgressIndicator(
                    Modifier.padding(20.dp),
                    color = Blue
                )
            }

            if (error.isNotBlank()) {
                InfoCard(
                    Color(0xFFFFF1EA),
                    "⚠",
                    "Connection error",
                    error
                )
            }

            SectionHeading("System status")

            InfoCard(
                Color(0xFFEAF0FF),
                "📡",
                "Backend connection",
                if (homeData != null) {
                    "NILM backend is responding successfully."
                } else {
                    "Waiting for backend connection."
                }
            )

            InfoCard(
                Color(0xFFE9F8F3),
                "⚡",
                "ESP32 data connection",
                if (homeData?.source?.contains(
                        "ESP32",
                        ignoreCase = true
                    ) == true
                ) {
                    "ESP32 is successfully sending power readings to the backend."
                } else {
                    "Waiting for ESP32 readings."
                }
            )

            SectionHeading("Appliance overview")

            InfoCard(
                Color(0xFFEAF0FF),
                "⚡",
                "Washing machine",
                "Latest ML prediction: ${
                    homeData?.latestPrediction ?: "Unavailable"
                }"
            )

            SectionHeading("Appliance health")

            InfoCard(
                Color(0xFFF0ECFF),
                "♡",
                "Current health status",
                homeData?.healthStatus
                    ?: "Health assessment unavailable."
            )

            SectionHeading("AI Energy Assistant")

            InfoCard(
                Color(0xFFEAF0FF),
                "✦",
                "Your smart energy companion",
                "Get energy-saving suggestions and understand appliance alerts."
            )

            SectionHeading("Data information")

            InfoCard(
                Color(0xFFFFF2E8),
                "ⓘ",
                "Sensor connection",
                "ESP32 currently sends simulated power readings over Wi-Fi. Physical electrical sensor integration is a future step."
            )
        }
    }
}

// --------------------------------------------------
// APPLIANCES SCREEN
// --------------------------------------------------

@Composable
fun AppliancesScreen() {

    var readings by remember {
        mutableStateOf("")
    }

    var result by remember {
        mutableStateOf("")
    }

    var isLoading by remember {
        mutableStateOf(false)
    }

    val handler = remember {
        Handler(Looper.getMainLooper())
    }

    fun predictAppliance() {

        if (isLoading) return

        val values = readings
            .split(",", "\n", " ")
            .mapNotNull {
                it.trim().takeIf { value ->
                    value.isNotEmpty()
                }
            }
            .mapNotNull {
                it.toDoubleOrNull()
            }

        if (values.size != 20) {
            result = "Please enter exactly 20 valid power readings."
            return
        }

        if (values.any {
                !it.isFinite() || it < 0
            }) {
            result = "Please enter valid non-negative readings."
            return
        }

        isLoading = true
        result = ""

        val request = JSONObject().apply {

            val array = JSONArray()

            values.forEach {
                array.put(it)
            }

            put("mains_history", array)
        }

        thread {

            var response = ""

            try {

                val json = apiRequest(
                    ML_API_URL,
                    "POST",
                    request.toString(),
                    30000
                )

                val prediction = json.optJSONObject("prediction")
                val anomaly = json.optJSONObject("anomaly")

                val predictionStatus =
                    prediction?.optString("status", "Unknown")
                        ?: "Unknown"

                val estimatedPower =
                    prediction?.optDouble(
                        "estimated_power_watts",
                        0.0
                    ) ?: 0.0

                val probability =
                    prediction?.optDouble(
                        "on_probability",
                        0.0
                    ) ?: 0.0

                val anomalyStatus =
                    anomaly?.optString("status", "Unavailable")
                        ?: "Unavailable"

                val anomalyMessage =
                    anomaly?.optString(
                        "message",
                        "No assessment available."
                    ) ?: "No assessment available."

                val latestPower =
                    anomaly?.optDouble(
                        "latest_power_watts",
                        0.0
                    ) ?: 0.0

                val baselinePower =
                    anomaly?.optDouble(
                        "baseline_power_watts",
                        0.0
                    ) ?: 0.0

                response = """
                    PREDICTION SUCCESSFUL!
                    
                    APPLIANCE: Washing Machine
                    
                    ML PREDICTION
                    Status: $predictionStatus
                    Estimated Power: $estimatedPower W
                    ON Probability: ${(probability * 100).toInt()}%
                    
                    APPLIANCE HEALTH ANALYSIS
                    Status: $anomalyStatus
                    Latest Power: $latestPower W
                    Baseline Power: $baselinePower W
                    
                    $anomalyMessage
                    
                    Database: Saved successfully
                """.trimIndent()

            } catch (e: Exception) {

                response = "Unable to connect to ML server. Check backend and Wi-Fi."
            }

            handler.post {
                result = response
                isLoading = false
            }
        }
    }
    fun predictUsingEsp32() {

        if (isLoading) return

        isLoading = true
        result = "Fetching latest ESP32 readings..."

        thread {

            var response = ""

            try {

                val summary = apiRequest(REPORTS_API_URL)

                val readingsArray =
                    summary.optJSONArray("recent_readings")
                        ?: throw Exception("No ESP32 readings found.")

                if (readingsArray.length() < 20) {
                    throw Exception(
                        "At least 20 ESP32 readings are required. Current readings: ${readingsArray.length()}"
                    )
                }

                val values = mutableListOf<Double>()

                for (i in 0 until readingsArray.length()) {

                    val item = readingsArray.optJSONObject(i)
                        ?: continue

                    values.add(
                        item.optDouble("power", 0.0)
                    )
                }

                if (values.size < 20) {
                    throw Exception("Not enough valid readings.")
                }

                // Backend returns newest first.
                // ML receives readings in chronological order.
                val latest20 = values.take(20).reversed()

                val request = JSONObject().apply {

                    val array = JSONArray()

                    latest20.forEach {
                        array.put(it)
                    }

                    put("mains_history", array)
                }

                val json = apiRequest(
                    ML_API_URL,
                    "POST",
                    request.toString()
                )

                val prediction = json.optJSONObject("prediction")
                val anomaly = json.optJSONObject("anomaly")

                response = """
                ESP32 ML PREDICTION SUCCESSFUL!

                DATA SOURCE: ESP32

                ML PREDICTION
                Status: ${prediction?.optString("status", "Unknown")}
                Estimated Power: ${
                    prediction?.optDouble("estimated_power_watts", 0.0)
                } W

                ON Probability: ${
                    (
                            (prediction?.optDouble("on_probability", 0.0)
                                ?: 0.0) * 100
                            ).toInt()
                }%

                HEALTH ANALYSIS
                Status: ${anomaly?.optString("status", "Unavailable")}

                ${anomaly?.optString(
                    "message",
                    "No assessment available."
                )}

                Readings used: 20
                Database: Saved successfully
            """.trimIndent()

            } catch (e: Exception) {

                response = "ESP32 prediction failed: ${e.message}"
            }

            handler.post {
                result = response
                isLoading = false
            }
        }
    }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 25.dp)
    ) {

        item {

            AppHeader(
                "My Appliances",
                "Monitor your connected devices"
            )

            InfoCard(
                Color(0xFFEAF0FF),
                "🏠",
                "Intelligent appliance monitoring",
                "NILM analyses electrical readings to identify appliance activity."
            )

            SectionHeading("Washing machine ML prediction")

            CardBlock {

                Text(
                    "Enter power readings",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = DarkText
                )

                Spacer(Modifier.height(7.dp))

                Text(
                    "Enter exactly 20 consecutive power readings in watts, separated by commas.",
                    fontSize = 12.sp,
                    color = GreyText
                )

                Spacer(Modifier.height(12.dp))

                OutlinedTextField(
                    value = readings,
                    onValueChange = {
                        readings = it
                    },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = {
                        Text(
                            "120, 125, 130, 128, 135...",
                            fontSize = 12.sp
                        )
                    },
                    minLines = 3,
                    shape = RoundedCornerShape(15.dp)
                )

                Spacer(Modifier.height(13.dp))

                Button(
                    onClick = {
                        predictAppliance()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !isLoading,
                    shape = RoundedCornerShape(14.dp)
                ) {

                    if (isLoading) {

                        CircularProgressIndicator(
                            Modifier.size(18.dp),
                            color = Color.White,
                            strokeWidth = 2.dp
                        )

                        Spacer(Modifier.width(10.dp))

                        Text("Analysing readings...")

                    } else {
                        Text("Predict Appliance Status")
                    }
                }
                Spacer(Modifier.height(10.dp))

                OutlinedButton(
                    onClick = {
                        predictUsingEsp32()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !isLoading,
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text("⚡ Predict Using ESP32 Readings")
                }
                if (result.isNotBlank()) {

                    Spacer(Modifier.height(15.dp))

                    HorizontalDivider()

                    Spacer(Modifier.height(12.dp))

                    Text(
                        "ML Prediction & Health Analysis",
                        fontWeight = FontWeight.Bold,
                        color = Blue
                    )

                    Spacer(Modifier.height(8.dp))

                    Surface(
                        color = Color(0xFFEAF0FF),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {

                        Text(
                            result,
                            Modifier.padding(14.dp),
                            color = DarkText,
                            fontSize = 12.sp
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))

                Text(
                    "The ML model predicts washing-machine ON/OFF status and estimates power. Statistical anomaly detection checks unusual household power patterns; it does not confirm appliance faults.",
                    fontSize = 11.sp,
                    color = GreyText
                )
            }

            SectionHeading("How it works")

            InfoCard(
                Color(0xFFE9F8F3),
                "⚡",
                "Intelligent monitoring",
                "NILM analyses total electrical signals to estimate individual appliance consumption."
            )

            SectionHeading("Supported appliances")

            listOf(
                "Refrigerator",
                "Air Conditioner",
                "Washing Machine",
                "Television",
                "Microwave",
                "Electric Fan"
            ).forEach { appliance ->

                InfoCard(
                    Color(0xFFEAF0FF),
                    "▦",
                    appliance,
                    if (appliance == "Washing Machine") {
                        "ML prediction available using power readings."
                    } else {
                        "Appliance identification model is not available yet."
                    }
                )
            }
        }
    }
}

// --------------------------------------------------
// REPORT DATA MODELS
// --------------------------------------------------

data class ReportsData(
    val totalAppliances: Int,
    val totalReadings: Int,
    val totalPredictions: Int,
    val latestPrediction: String,
    val estimatedPower: Double,
    val onProbability: Double
)

data class AnalyticsReading(
    val power: Double,
    val timestamp: String
)

data class AnalyticsPrediction(
    val prediction: String,
    val estimatedPower: Double,
    val onProbability: Double,
    val timestamp: String
)

data class AnalyticsData(
    val period: String,
    val totalReadings: Int,
    val totalPredictions: Int,
    val averagePower: Double,
    val maximumPower: Double,
    val readings: List<AnalyticsReading>,
    val predictions: List<AnalyticsPrediction>
)

// --------------------------------------------------
// REPORTS SCREEN
// --------------------------------------------------

@Composable
fun ReportsScreen() {

    var reports by remember {
        mutableStateOf<ReportsData?>(null)
    }

    var analytics by remember {
        mutableStateOf<AnalyticsData?>(null)
    }

    var selectedPeriod by remember {
        mutableStateOf("daily")
    }

    var isLoading by remember {
        mutableStateOf(false)
    }

    var errorMessage by remember {
        mutableStateOf("")
    }

    val handler = remember {
        Handler(Looper.getMainLooper())
    }

    fun fetchReports(period: String) {

        if (isLoading) return

        selectedPeriod = period
        isLoading = true
        errorMessage = ""

        thread {

            try {

                val summaryJson = apiRequest(REPORTS_API_URL)

                val latest = summaryJson.optJSONObject(
                    "latest_prediction"
                )

                val summaryData = ReportsData(
                    totalAppliances = summaryJson.optInt(
                        "total_appliances"
                    ),
                    totalReadings = summaryJson.optInt(
                        "total_readings"
                    ),
                    totalPredictions = summaryJson.optInt(
                        "total_predictions"
                    ),
                    latestPrediction = latest?.optString(
                        "prediction",
                        "No prediction"
                    ) ?: "No prediction",
                    estimatedPower = latest?.optDouble(
                        "estimated_power",
                        0.0
                    ) ?: 0.0,
                    onProbability = latest?.optDouble(
                        "on_probability",
                        0.0
                    ) ?: 0.0
                )

                val analyticsJson = apiRequest(
                    "$ANALYTICS_API_URL?period=$period"
                )

                val readings = mutableListOf<AnalyticsReading>()
                val predictions = mutableListOf<AnalyticsPrediction>()

                val readingArray =
                    analyticsJson.optJSONArray("readings")
                        ?: JSONArray()

                for (i in 0 until readingArray.length()) {

                    val item = readingArray.getJSONObject(i)

                    readings.add(
                        AnalyticsReading(
                            item.optDouble("power"),
                            item.optString("timestamp")
                        )
                    )
                }

                val predictionArray =
                    analyticsJson.optJSONArray("predictions")
                        ?: JSONArray()

                for (i in 0 until predictionArray.length()) {

                    val item = predictionArray.getJSONObject(i)

                    predictions.add(
                        AnalyticsPrediction(
                            item.optString("prediction"),
                            item.optDouble("estimated_power"),
                            item.optDouble("on_probability"),
                            item.optString("timestamp")
                        )
                    )
                }

                val analyticsData = AnalyticsData(
                    period = analyticsJson.optString("period"),
                    totalReadings = analyticsJson.optInt(
                        "total_readings"
                    ),
                    totalPredictions = analyticsJson.optInt(
                        "total_predictions"
                    ),
                    averagePower = analyticsJson.optDouble(
                        "average_power"
                    ),
                    maximumPower = analyticsJson.optDouble(
                        "maximum_power"
                    ),
                    readings = readings,
                    predictions = predictions
                )

                handler.post {

                    reports = summaryData
                    analytics = analyticsData
                    isLoading = false
                }

            } catch (e: Exception) {

                handler.post {

                    errorMessage =
                        "Unable to load reports. Check your backend connection."

                    isLoading = false
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        fetchReports("daily")
    }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 25.dp)
    ) {

        item {

            AppHeader(
                "Energy Reports",
                "Your electricity consumption insights"
            )

            SectionHeading("Analytics period")

            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {

                listOf(
                    "daily",
                    "weekly",
                    "monthly"
                ).forEach { period ->

                    val selected = selectedPeriod == period

                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .clickable {
                                fetchReports(period)
                            },
                        shape = RoundedCornerShape(13.dp),
                        color = if (selected) Blue else Color.White
                    ) {

                        Text(
                            period.replaceFirstChar {
                                it.uppercase()
                            },
                            modifier = Modifier.padding(
                                vertical = 13.dp
                            ),
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            color = if (selected) Color.White else DarkText,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.End
            ) {

                TextButton(
                    onClick = {
                        fetchReports(selectedPeriod)
                    },
                    enabled = !isLoading
                ) {
                    Text("↻ Refresh")
                }
            }

            if (isLoading) {

                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(35.dp),
                    contentAlignment = Alignment.Center
                ) {

                    CircularProgressIndicator(color = Blue)
                }

            } else if (errorMessage.isNotBlank()) {

                InfoCard(
                    Color(0xFFFFF1EA),
                    "⚠",
                    "Connection error",
                    errorMessage
                )

                Button(
                    onClick = {
                        fetchReports(selectedPeriod)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                ) {
                    Text("Try Again")
                }

            } else {

                val summary = reports
                val data = analytics

                if (summary != null && data != null) {

                    SectionHeading("Consumption overview")

                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {

                        AnalyticsMetricCard(
                            "Average power",
                            "${data.averagePower} W",
                            Blue,
                            Modifier.weight(1f)
                        )

                        AnalyticsMetricCard(
                            "Maximum power",
                            "${data.maximumPower} W",
                            Peach,
                            Modifier.weight(1f)
                        )
                    }

                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {

                        AnalyticsMetricCard(
                            "Readings",
                            "${data.totalReadings}",
                            Mint,
                            Modifier.weight(1f)
                        )

                        AnalyticsMetricCard(
                            "Predictions",
                            "${data.totalPredictions}",
                            Lavender,
                            Modifier.weight(1f)
                        )
                    }

                    SectionHeading("Power consumption chart")

                    CardBlock {

                        Text(
                            "Power readings (Watts)",
                            fontSize = 13.sp,
                            color = GreyText
                        )

                        Spacer(Modifier.height(18.dp))

                        if (data.readings.isEmpty()) {

                            Text(
                                "No readings available for this period.",
                                color = GreyText,
                                fontSize = 12.sp
                            )

                        } else {
                            PowerBarChart(data.readings)
                        }
                    }

                    SectionHeading("Prediction history")

                    CardBlock {

                        if (data.predictions.isEmpty()) {

                            Text(
                                "No predictions available for this period.",
                                color = GreyText,
                                fontSize = 12.sp
                            )

                        } else {

                            data.predictions.forEachIndexed {
                                    index, prediction ->

                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {

                                    Surface(
                                        color = if (
                                            prediction.prediction == "ON"
                                        ) {
                                            Color(0xFFE9F8F3)
                                        } else {
                                            Color(0xFFEAF0FF)
                                        },
                                        shape = RoundedCornerShape(12.dp)
                                    ) {

                                        Text(
                                            prediction.prediction,
                                            Modifier.padding(11.dp),
                                            color = if (
                                                prediction.prediction == "ON"
                                            ) Mint else Blue,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.sp
                                        )
                                    }

                                    Spacer(Modifier.width(12.dp))

                                    Column(
                                        Modifier.weight(1f)
                                    ) {

                                        Text(
                                            "${prediction.estimatedPower} W",
                                            color = DarkText,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 13.sp
                                        )

                                        Text(
                                            prediction.timestamp.replace(
                                                "T",
                                                " "
                                            ),
                                            color = GreyText,
                                            fontSize = 10.sp
                                        )
                                    }

                                    Text(
                                        "${(prediction.onProbability * 100).toInt()}%",
                                        color = Blue,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp
                                    )
                                }

                                if (index != data.predictions.lastIndex) {
                                    HorizontalDivider(
                                        color = Color(0xFFF0F1F6)
                                    )
                                }
                            }
                        }
                    }

                    SectionHeading("Database overview")

                    InfoCard(
                        Color(0xFFEAF0FF),
                        "▦",
                        "Registered appliances",
                        "${summary.totalAppliances} appliances stored"
                    )

                    InfoCard(
                        Color(0xFFE9F8F3),
                        "⚡",
                        "Total readings",
                        "${summary.totalReadings} readings stored"
                    )

                    InfoCard(
                        Color(0xFFF0ECFF),
                        "✦",
                        "Total predictions",
                        "${summary.totalPredictions} predictions saved"
                    )

                    SectionHeading("Latest ML prediction")

                    CardBlock {

                        Text(
                            "Washing Machine",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = DarkText
                        )

                        Spacer(Modifier.height(10.dp))

                        Text(
                            summary.latestPrediction,
                            fontSize = 28.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (
                                summary.latestPrediction == "ON"
                            ) Mint else Blue
                        )

                        Spacer(Modifier.height(12.dp))

                        SmallMetric(
                            "Estimated power",
                            "${summary.estimatedPower} W"
                        )

                        Spacer(Modifier.height(10.dp))

                        SmallMetric(
                            "ON probability",
                            "${(summary.onProbability * 100).toInt()}%"
                        )
                    }

                    SectionHeading("Data information")

                    InfoCard(
                        Color(0xFFFFF2E8),
                        "ⓘ",
                        "SQLite database",
                        "Analytics are calculated from readings stored in the NILM backend, including ESP32 simulated power data."
                    )
                }
            }
        }
    }
}

// --------------------------------------------------
// ANALYTICS METRIC CARD
// --------------------------------------------------

@Composable
fun AnalyticsMetricCard(
    title: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {

    Card(
        modifier = modifier.padding(vertical = 5.dp),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = Color.White
        ),
        elevation = CardDefaults.cardElevation(2.dp)
    ) {

        Column(Modifier.padding(15.dp)) {

            Text(
                title,
                color = GreyText,
                fontSize = 11.sp
            )

            Spacer(Modifier.height(8.dp))

            Text(
                value,
                color = accent,
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

// --------------------------------------------------
// POWER BAR CHART
// --------------------------------------------------

@Composable
fun PowerBarChart(
    readings: List<AnalyticsReading>
) {

    val chartReadings = readings.takeLast(20)

    val maxPower = (
            chartReadings.maxOfOrNull { it.power } ?: 1.0
            ).coerceAtLeast(1.0)

    Column {

        Row(
            Modifier
                .fillMaxWidth()
                .height(155.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.Bottom
        ) {

            chartReadings.forEach { reading ->

                val fraction = (
                        reading.power / maxPower
                        ).toFloat().coerceIn(0.03f, 1f)

                Column(
                    Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Bottom
                ) {

                    Text(
                        reading.power.toInt().toString(),
                        fontSize = 8.sp,
                        color = GreyText
                    )

                    Spacer(Modifier.height(4.dp))

                    Box(
                        Modifier
                            .fillMaxWidth()
                            .fillMaxHeight(fraction)
                            .background(
                                Blue,
                                RoundedCornerShape(
                                    topStart = 6.dp,
                                    topEnd = 6.dp
                                )
                            )
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        HorizontalDivider(
            color = Color(0xFFE8EBF2)
        )

        Spacer(Modifier.height(8.dp))

        Text(
            "Showing the latest ${chartReadings.size} readings",
            color = GreyText,
            fontSize = 10.sp
        )
    }
}

// --------------------------------------------------
// HEALTH DATA MODELS
// --------------------------------------------------

data class HealthAlertItem(
    val severity: String,
    val message: String,
    val timestamp: String,
    val appliance: String
)

data class HealthAssessment(
    val status: String,
    val message: String,
    val latestPower: Double,
    val baselinePower: Double
)

// --------------------------------------------------
// HEALTH SCREEN
// --------------------------------------------------

@Composable
fun HealthScreen() {

    var alerts by remember {
        mutableStateOf<List<HealthAlertItem>>(emptyList())
    }

    var assessment by remember {
        mutableStateOf<HealthAssessment?>(null)
    }

    var isLoading by remember {
        mutableStateOf(false)
    }

    var errorMessage by remember {
        mutableStateOf("")
    }

    var hasLoaded by remember {
        mutableStateOf(false)
    }

    val handler = remember {
        Handler(Looper.getMainLooper())
    }

    fun fetchHealthAlerts() {

        if (isLoading) return

        isLoading = true
        errorMessage = ""

        thread {

            var fetchedAlerts = emptyList<HealthAlertItem>()
            var fetchedAssessment: HealthAssessment? = null
            var fetchError = ""

            try {

                val json = apiRequest(
                    HEALTH_ALERTS_API_URL
                )

                val current = json.optJSONObject(
                    "current_assessment"
                )

                fetchedAssessment = current?.let {

                    HealthAssessment(
                        status = it.optString(
                            "status",
                            "Unknown"
                        ),
                        message = it.optString(
                            "message",
                            "No assessment available."
                        ),
                        latestPower = it.optDouble(
                            "latest_power_watts",
                            0.0
                        ),
                        baselinePower = it.optDouble(
                            "baseline_power_watts",
                            0.0
                        )
                    )
                }

                val alertsArray =
                    json.optJSONArray("alerts") ?: JSONArray()

                val parsedAlerts = mutableListOf<HealthAlertItem>()

                for (i in 0 until alertsArray.length()) {

                    val item = alertsArray.optJSONObject(i)
                        ?: continue

                    parsedAlerts.add(
                        HealthAlertItem(
                            severity = item.optString(
                                "severity",
                                "Warning"
                            ),
                            message = item.optString(
                                "message",
                                "Unusual power behaviour detected."
                            ),
                            timestamp = item.optString(
                                "timestamp",
                                ""
                            ),
                            appliance = item.optString(
                                "appliance",
                                "Household"
                            )
                        )
                    )
                }

                fetchedAlerts = parsedAlerts

            } catch (e: Exception) {

                fetchError =
                    "Unable to load health alerts. Check your backend."
            }

            handler.post {

                alerts = fetchedAlerts
                assessment = fetchedAssessment
                errorMessage = fetchError
                isLoading = false
                hasLoaded = true
            }
        }
    }

    LaunchedEffect(Unit) {
        fetchHealthAlerts()
    }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 25.dp)
    ) {

        item {

            AppHeader(
                "Appliance Health",
                "Monitor unusual power behaviour"
            )

            InfoCard(
                Color(0xFFE9F8F3),
                "♡",
                "Health monitoring",
                "The system checks submitted power readings for unusual patterns using statistical anomaly detection."
            )

            SectionHeading("Current health status")

            if (assessment != null) {

                val current = assessment!!

                val statusColor = when (
                    current.status.lowercase()
                ) {
                    "critical" -> Color(0xFFD9534F)
                    "warning" -> Color(0xFFE59A35)
                    "normal" -> Mint
                    else -> GreyText
                }

                CardBlock {

                    Text(
                        "CURRENT ASSESSMENT",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = GreyText
                    )

                    Spacer(Modifier.height(10.dp))

                    Text(
                        current.status.uppercase(),
                        fontSize = 25.sp,
                        fontWeight = FontWeight.Bold,
                        color = statusColor
                    )

                    Spacer(Modifier.height(10.dp))

                    Text(
                        current.message,
                        fontSize = 13.sp,
                        color = DarkText
                    )

                    Spacer(Modifier.height(12.dp))

                    HorizontalDivider()

                    Spacer(Modifier.height(12.dp))

                    SmallMetric(
                        "Latest household power",
                        "${current.latestPower} W"
                    )

                    Spacer(Modifier.height(10.dp))

                    SmallMetric(
                        "Recent baseline power",
                        "${current.baselinePower} W"
                    )
                }

            } else if (hasLoaded && errorMessage.isBlank()) {

                InfoCard(
                    Color(0xFFEAF0FF),
                    "ⓘ",
                    "Assessment unavailable",
                    "Submit at least 20 readings to generate a health assessment."
                )
            }

            SectionHeading("Health alerts")

            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.End
            ) {

                TextButton(
                    onClick = {
                        fetchHealthAlerts()
                    },
                    enabled = !isLoading
                ) {
                    Text("↻ Refresh")
                }
            }

            if (isLoading && !hasLoaded) {

                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(30.dp),
                    contentAlignment = Alignment.Center
                ) {

                    CircularProgressIndicator(color = Blue)
                }

            } else if (errorMessage.isNotBlank()) {

                InfoCard(
                    Color(0xFFFFF1EA),
                    "⚠",
                    "Connection error",
                    errorMessage
                )

                Button(
                    onClick = {
                        fetchHealthAlerts()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                    enabled = !isLoading
                ) {
                    Text("Try Again")
                }

            } else if (alerts.isEmpty()) {

                InfoCard(
                    Color(0xFFE9F8F3),
                    "✓",
                    "No warning or critical alerts",
                    "No unusual power patterns have been stored as alerts. This does not prove that every appliance is fault-free."
                )

            } else {

                alerts.forEach { alert ->

                    val severityColor = when (
                        alert.severity.lowercase()
                    ) {
                        "critical" -> Color(0xFFD9534F)
                        "warning" -> Color(0xFFE59A35)
                        else -> Mint
                    }

                    Card(
                        Modifier
                            .fillMaxWidth()
                            .padding(
                                horizontal = 20.dp,
                                vertical = 5.dp
                            ),
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = Color.White
                        ),
                        elevation = CardDefaults.cardElevation(2.dp)
                    ) {

                        Column(Modifier.padding(16.dp)) {

                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {

                                Text(
                                    alert.appliance,
                                    Modifier.weight(1f),
                                    color = DarkText,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp
                                )

                                Surface(
                                    color = severityColor.copy(
                                        alpha = 0.13f
                                    ),
                                    shape = RoundedCornerShape(10.dp)
                                ) {

                                    Text(
                                        alert.severity.uppercase(),
                                        Modifier.padding(
                                            horizontal = 10.dp,
                                            vertical = 6.dp
                                        ),
                                        color = severityColor,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }

                            Spacer(Modifier.height(10.dp))

                            Text(
                                alert.message,
                                color = DarkText,
                                fontSize = 13.sp
                            )

                            if (alert.timestamp.isNotBlank()) {

                                Spacer(Modifier.height(8.dp))

                                Text(
                                    alert.timestamp.replace("T", " "),
                                    color = GreyText,
                                    fontSize = 10.sp
                                )
                            }
                        }
                    }
                }
            }

            SectionHeading("Monitoring features")

            InfoCard(
                Color(0xFFEAF0FF),
                "⌁",
                "Abnormal power detection",
                "Uses median and median absolute deviation to identify unusual changes in submitted power readings."
            )

            InfoCard(
                Color(0xFFFFF2E8),
                "✦",
                "Early warnings",
                "Warning and critical alerts help users investigate unusual electricity consumption."
            )

            SectionHeading("Maintenance reminders")

            InfoCard(
                Color(0xFFE9F8F3),
                "🛠",
                "Smart maintenance",
                "Use detected patterns as an indication to inspect an appliance. These alerts are not confirmed fault diagnoses."
            )

            SectionHeading("Nearby repair services")

            RepairServicesCard()
        }
    }
}

// --------------------------------------------------
// REPAIR SERVICES
// --------------------------------------------------

@Composable
fun RepairServicesCard() {

    val context = LocalContext.current

    CardBlock {

        Text(
            "Find appliance technicians",
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            color = DarkText
        )

        Spacer(Modifier.height(6.dp))

        Text(
            "Explore repair services around Bengaluru, Karnataka.",
            fontSize = 12.sp,
            color = GreyText
        )

        Spacer(Modifier.height(15.dp))

        listOf(
            "Refrigerator repair",
            "AC repair",
            "Washing machine repair",
            "Electrical services",
            "Microwave repair"
        ).forEach { service ->

            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {

                Text("🛠", fontSize = 19.sp)

                Spacer(Modifier.width(12.dp))

                Text(
                    service,
                    Modifier.weight(1f),
                    color = DarkText,
                    fontSize = 13.sp
                )

                Text(
                    "Find",
                    color = Blue,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clickable {

                        val query = Uri.encode(
                            "$service near Bengaluru Karnataka"
                        )

                        val intent = Intent(
                            Intent.ACTION_VIEW,
                            Uri.parse(
                                "https://www.google.com/maps/search/?api=1&query=$query"
                            )
                        )

                        context.startActivity(intent)
                    }
                )
            }

            HorizontalDivider(
                color = Color(0xFFF0F1F6)
            )
        }
    }
}

// --------------------------------------------------
// AI ASSISTANT
// --------------------------------------------------

data class ChatMessage(
    val message: String,
    val isUser: Boolean
)

@Composable
fun AIAssistantScreen() {

    var input by remember {
        mutableStateOf("")
    }

    var isLoading by remember {
        mutableStateOf(false)
    }

    val messages = remember {
        mutableStateListOf(
            ChatMessage(
                "Hey! 👋 I'm your NILM Energy Assistant. Ask me about electricity usage, appliance health or energy-saving tips.",
                false
            )
        )
    }

    val history = remember {
        mutableStateListOf<JSONObject>()
    }

    val suggestions = listOf(
        "How can I reduce my electricity bill?",
        "How does NILM work?",
        "Why is appliance health monitoring important?",
        "Give me energy-saving tips"
    )

    val handler = remember {
        Handler(Looper.getMainLooper())
    }

    fun sendMessage(text: String) {

        if (text.isBlank() || isLoading) return

        val userMessage = text.trim()

        messages.add(
            ChatMessage(userMessage, true)
        )

        input = ""
        isLoading = true

        val requestHistory = JSONArray()

        history.forEach {
            requestHistory.put(it)
        }

        val request = JSONObject().apply {
            put("message", userMessage)
            put("history", requestHistory)
        }

        thread {

            var responseText = ""

            try {

                val json = apiRequest(
                    CHAT_API_URL,
                    "POST",
                    request.toString(),
                    60000
                )

                responseText = json.optString(
                    "reply",
                    "I couldn't understand the server response."
                )

            } catch (e: Exception) {

                responseText =
                    "I couldn't connect to the AI server. Check your backend and Wi-Fi."
            }

            handler.post {

                if (responseText.isNotBlank() &&
                    !responseText.startsWith("I couldn't connect")
                ) {

                    history.add(
                        JSONObject().apply {
                            put("role", "user")
                            put("content", userMessage)
                        }
                    )

                    history.add(
                        JSONObject().apply {
                            put("role", "assistant")
                            put("content", responseText)
                        }
                    )

                    while (history.size > 10) {
                        history.removeAt(0)
                    }
                }

                messages.add(
                    ChatMessage(responseText, false)
                )

                isLoading = false
            }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(Background)
    ) {

        AppHeader(
            "AI Assistant ✦",
            "Your personal energy companion"
        )

        Surface(
            color = Color(0xFFE9F8F3),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
        ) {

            Text(
                "✦ Powered by Groq AI",
                Modifier.padding(12.dp),
                fontSize = 12.sp,
                color = Color(0xFF279C7B),
                fontWeight = FontWeight.SemiBold
            )
        }

        LazyColumn(
            Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(16.dp)
        ) {

            items(messages) { message ->

                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = if (message.isUser) {
                        Arrangement.End
                    } else {
                        Arrangement.Start
                    }
                ) {

                    Surface(
                        color = if (message.isUser) {
                            Color(0xFFEAF0FF)
                        } else {
                            Color.White
                        },
                        shape = RoundedCornerShape(18.dp),
                        shadowElevation = 1.dp,
                        modifier = Modifier
                            .widthIn(max = 290.dp)
                            .padding(vertical = 5.dp)
                    ) {

                        Text(
                            message.message,
                            Modifier.padding(14.dp),
                            color = DarkText,
                            fontSize = 13.sp,
                            lineHeight = 19.sp
                        )
                    }
                }
            }

            if (isLoading) {

                item {

                    CircularProgressIndicator(
                        Modifier.size(20.dp),
                        color = Blue
                    )
                }
            }

            item {

                Spacer(Modifier.height(10.dp))

                Text(
                    "TRY ASKING",
                    color = GreyText,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )

                Spacer(Modifier.height(8.dp))

                suggestions.forEach { suggestion ->

                    Surface(
                        color = Color.White,
                        shape = RoundedCornerShape(15.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .clickable {
                                sendMessage(suggestion)
                            }
                    ) {

                        Text(
                            suggestion,
                            Modifier.padding(13.dp),
                            color = Blue,
                            fontSize = 12.sp
                        )
                    }
                }
            }
        }

        Row(
            Modifier
                .fillMaxWidth()
                .background(Color.White)
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {

            OutlinedTextField(
                value = input,
                onValueChange = {
                    input = it
                },
                modifier = Modifier.weight(1f),
                placeholder = {
                    Text(
                        "Ask anything...",
                        fontSize = 13.sp
                    )
                },
                shape = RoundedCornerShape(18.dp),
                singleLine = true,
                enabled = !isLoading,
                keyboardOptions = KeyboardOptions(
                    imeAction = ImeAction.Send
                ),
                keyboardActions = KeyboardActions(
                    onSend = {
                        sendMessage(input)
                    }
                )
            )

            Spacer(Modifier.width(8.dp))

            Button(
                onClick = {
                    sendMessage(input)
                },
                enabled = !isLoading && input.isNotBlank(),
                shape = RoundedCornerShape(15.dp)
            ) {
                Text("➤")
            }
        }
    }
}

// --------------------------------------------------
// PROFILE SCREEN
// --------------------------------------------------

@Composable
fun ProfileScreen() {

    var notifications by remember {
        mutableStateOf(true)
    }

    LazyColumn(Modifier.fillMaxSize()) {

        item {

            AppHeader(
                "My Profile",
                "Manage your preferences"
            )

            InfoCard(
                Color(0xFFEAF0FF),
                "✦",
                "NILM",
                "Intelligent Appliance Health Monitoring"
            )

            SectionHeading("Preferences")

            CardBlock {

                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {

                    Column(Modifier.weight(1f)) {

                        Text(
                            "Notifications",
                            fontWeight = FontWeight.SemiBold,
                            color = DarkText
                        )

                        Text(
                            "Receive appliance health alerts",
                            fontSize = 12.sp,
                            color = GreyText
                        )
                    }

                    Switch(
                        checked = notifications,
                        onCheckedChange = {
                            notifications = it
                        }
                    )
                }
            }

            SectionHeading("Location")

            InfoCard(
                Color(0xFFE9F8F3),
                "📍",
                "Bengaluru, Karnataka",
                "Used as the service search area."
            )

            SectionHeading("About")

            InfoCard(
                Color(0xFFF0ECFF),
                "ⓘ",
                "Application version 2.0",
                "NILM Intelligent Appliance Health Monitor"
            )
        }
    }
}

// --------------------------------------------------
// REUSABLE COMPONENTS
// --------------------------------------------------

@Composable
fun SectionHeading(title: String) {

    Text(
        title,
        Modifier.padding(
            start = 21.dp,
            end = 20.dp,
            top = 23.dp,
            bottom = 12.dp
        ),
        fontSize = 17.sp,
        fontWeight = FontWeight.Bold,
        color = DarkText
    )
}

@Composable
fun CardBlock(
    content: @Composable ColumnScope.() -> Unit
) {

    Card(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        shape = RoundedCornerShape(21.dp),
        colors = CardDefaults.cardColors(
            containerColor = Color.White
        ),
        elevation = CardDefaults.cardElevation(2.dp)
    ) {

        Column(
            Modifier.padding(18.dp),
            content = content
        )
    }
}

@Composable
fun InfoCard(
    cardColor: Color,
    icon: String,
    title: String,
    description: String
) {

    Card(
        Modifier
            .fillMaxWidth()
            .padding(
                horizontal = 20.dp,
                vertical = 5.dp
            ),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = Color.White
        ),
        elevation = CardDefaults.cardElevation(2.dp)
    ) {

        Row(
            Modifier.padding(17.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {

            Surface(
                color = cardColor,
                shape = RoundedCornerShape(15.dp)
            ) {

                Text(
                    icon,
                    Modifier.padding(14.dp),
                    fontSize = 22.sp
                )
            }

            Spacer(Modifier.width(14.dp))

            Column {

                Text(
                    title,
                    fontWeight = FontWeight.SemiBold,
                    color = DarkText,
                    fontSize = 14.sp
                )

                Spacer(Modifier.height(5.dp))

                Text(
                    description,
                    color = GreyText,
                    fontSize = 12.sp,
                    lineHeight = 17.sp
                )
            }
        }
    }
}

@Composable
fun SmallMetric(
    label: String,
    value: String
) {

    Column {

        Text(
            label,
            fontSize = 11.sp,
            color = GreyText
        )

        Spacer(Modifier.height(5.dp))

        Text(
            value,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            color = DarkText
        )
    }
}

@Composable
fun MetricCard(
    title: String,
    value: String,
    accent: Color
) {

    CardBlock {

        Text(
            title,
            color = GreyText,
            fontSize = 12.sp
        )

        Spacer(Modifier.height(7.dp))

        Text(
            value,
            color = accent,
            fontSize = 23.sp,
            fontWeight = FontWeight.Bold
        )
    }
}