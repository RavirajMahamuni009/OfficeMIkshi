package listener;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.io.PrintWriter;
import java.text.SimpleDateFormat;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Date;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import org.apache.logging.log4j.ThreadContext;
import org.testng.ISuite;
import org.testng.ISuiteListener;
import org.testng.ITestContext;
import org.testng.ITestListener;
import org.testng.ITestResult;
import org.testng.SkipException;
import org.testng.xml.XmlSuite;

import com.microsoft.playwright.Page;

import io.qameta.allure.Allure;
import pw.base.PWBaseTest;
import pw.utils.PWLog;

/**
 * Author Tapan, Feb 26
 * 
 */
public class PWExecutionController implements ISuiteListener, ITestListener {
	private String runFolder;
	private boolean rerun = false;
	private final Set<String> alreadyExecuted = new HashSet<>();
	private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm:ss");
	public static final Map<String, String> SUITE_PARAMS = new ConcurrentHashMap<>();
	// Console execution counters
	private static int totalTests = 0;
	private static int currentTest = 0;
	private static int passed = 0;
	private static int failed = 0;
	private static int skipped = 0;

	// =========================================
	// SUITE START (Creates folder + initializes logger)
	// =========================================
	@Override
	public void onStart(ISuite suite) {
		SUITE_PARAMS.clear(); // safety if re-run in same JVM
		suite.getXmlSuite().getParameters().forEach((k, v) -> SUITE_PARAMS.put(k, v));
//		System.out.println("Suite Parameters Loaded: " + SUITE_PARAMS);
		XmlSuite xmlSuite = suite.getXmlSuite();
		SUITE_PARAMS.put("suiteName", suite.getName());
		// XML file name
		if (xmlSuite.getFileName() != null) {
			File file = new File(xmlSuite.getFileName());
			SUITE_PARAMS.put("suiteFileName", file.getName().replace(".xml", ""));
		}
		// Parallel mode
		if (xmlSuite.getParallel() != null) {
			SUITE_PARAMS.put("parallelMode", xmlSuite.getParallel().toString());
		}
		String reports = suite.getParameter("reportFolderName");
		if (reports == null) // By default if user does not specify it still needs this.
			reports = "reports" + File.separator + "RunID-";
		String xmlPath = suite.getXmlSuite().getFileName();
		String suiteName;
		if (xmlPath != null) {
			suiteName = new File(xmlPath).getName().replace(".xml", "");
		} else {
			suiteName = suite.getName();
		}
	//	String timestamp = new SimpleDateFormat("yyyy-MM-dd-HH-mm-ss").format(new Date());
		String timestamp = new SimpleDateFormat("ddMMyyHHmmss").format(new Date());
		System.setProperty("timestamp", timestamp);
		runFolder = reports + timestamp + "-" + suiteName;
		String currDir = System.getProperty("user.dir") + File.separator + runFolder;
		System.setProperty("execution.dir", currDir);
		new File(runFolder).mkdirs();
		PWLog.init(runFolder);
		PWLog.info("=== SUITE START === " + suite.getName());
		PWLog.info("======================================");
		PWLog.info("Execution Started for Suite: " + suiteName);
		PWLog.info("======================================");
	}

	// =========================================
	// TEST CONTEXT START
	// =========================================
	@Override
	public void onStart(ITestContext context) {
		PWLog.info("=== TEST CONTEXT START === " + context.getName());
		totalTests = context.getAllTestMethods().length;
		System.out.println("\n=====================================================");
		System.out.println("Suite: " + context.getSuite().getName());
		System.out.println("Total Tests: " + totalTests);
		System.out.println("=====================================================\n");
		rerun = Boolean.TRUE.equals(context.getSuite().getAttribute("rerun"));
		PWLog.info("Execution started. Rerun mode: " + rerun);
		if (rerun) {
			loadExecutedTests();
		}
		ensureCsvHeader();
	}

	@Override
	public void onTestStart(ITestResult result) {
		PWLog.incrementTest();
		currentTest++;
		String className = result.getTestClass().getRealClass().getSimpleName();
		String methodName = result.getMethod().getMethodName();
		String key = (className + "#" + methodName).toLowerCase();
		System.out.println("[" + currentTest + "/" + totalTests + "] STARTING  " + className + "." + methodName);
		PWLog.classLog(className, "INFO", "Starting test method: " + key);
		String logFile = "logs/" + className + ".log";
		ThreadContext.put("logFileName", logFile);
		ThreadContext.put("threadLabel", Thread.currentThread().getName());
		if (rerun && alreadyExecuted.contains(key)) {
			PWLog.warn("Skipping already executed test: " + key);
			throw new SkipException("Skipping (already executed): " + key);
		}
		PWLog.classLog(className, "INFO", "Starting test: " + key);
	}

	// =========================================
	// TEST RESULTS
	// =========================================
	@Override
	public void onTestSuccess(ITestResult result) {
		if (PWLog.getStepFailureCount() > 0) {
			return; // Prevent success logging if framework detected step failures
		}
		passed++;
		String name = result.getTestClass().getRealClass().getSimpleName() + "." + result.getMethod().getMethodName();
		System.out.println("✔ PASSED   " + name);
		logResult(result, "PASSED");
		PWLog.incrementPass();
		Page currentPage = PWBaseTest.getPage();
		if (currentPage != null) {
			byte[] screenshot = currentPage.screenshot(new Page.ScreenshotOptions().setFullPage(true));
			String testName = result.getMethod().getMethodName();
			Allure.addAttachment(testName + " - Success Screenshot", "image/png", new ByteArrayInputStream(screenshot),
					"png");
		}
	}

	@Override
	public void onTestFailure(ITestResult result) {
		PWLog.incrementFail(); // suite-level counter
		logResult(result, "FAILED");
		failed++;
		String name = result.getTestClass().getRealClass().getSimpleName() + "." + result.getMethod().getMethodName();
		System.out.println("❌ FAILED   " + name);
		String className = result.getTestClass().getRealClass().getSimpleName();
		Throwable error = result.getThrowable();
		if (error != null) {
			PWBaseTest.getFailureContext().setErrorMessage(error.toString());
			PWLog.classLog(className, "ERROR",
					result.getMethod().getMethodName() + " -- Failure Reason: " + error.getMessage());
		}
//		try {
//			Page page = PWBaseTest.getPage();
//			if (page != null) {
//				byte[] screenshot = page.screenshot();
//				Allure.addAttachment("Failure Screenshot", "image/png", new ByteArrayInputStream(screenshot), "png");
//			}
//		} catch (Exception e) {
//			PWLog.info("Screenshot capture failed: " + e.getMessage());
//		}
	}

	@Override
	public void onTestSkipped(ITestResult result) {
		skipped++;
		String name = result.getTestClass().getRealClass().getSimpleName() + "." + result.getMethod().getMethodName();
		System.out.println("⚠ SKIPPED  " + name);
		logResult(result, "SKIPPED");
	}

	private void logResult(ITestResult result, String status) {
		File csvFile = new File(runFolder, "TC_Executed.csv");
		synchronized (this) { // protect CSV write in parallel
			try (PrintWriter out = new PrintWriter(new BufferedWriter(new FileWriter(csvFile, true)))) {
				String className = result.getTestClass().getRealClass().getSimpleName();
				String methodName = result.getMethod().getMethodName();
				LocalDate date = LocalDate.now();
				String startTime = LocalDateTime
						.ofInstant(Instant.ofEpochMilli(result.getStartMillis()), ZoneId.systemDefault())
						.format(TIME_FMT);
				String endTime = LocalDateTime
						.ofInstant(Instant.ofEpochMilli(result.getEndMillis()), ZoneId.systemDefault())
						.format(TIME_FMT);
				long durationSec = (result.getEndMillis() - result.getStartMillis()) / 1000;
				String duration = String.format("%02d:%02d:%02d", durationSec / 3600, (durationSec % 3600) / 60,
						durationSec % 60);
				String exceptionMessage = "";
				if (result.getThrowable() != null && result.getThrowable().getMessage() != null) {
					exceptionMessage = result.getThrowable().getMessage().replace(",", " | ");
				}
				out.println(className + "," + methodName + "," + status + "," + date + "," + startTime + "," + endTime
						+ "," + duration + "," + exceptionMessage);
				PWLog.classLog(className, "INFO",
						"Test " + className + "#" + methodName + " completed with status: " + status);
			} catch (IOException e) {
				PWLog.error("Error writing test result to CSV: " + e.getMessage());
			}
		}
	}

	// =========================================
	// RERUN SUPPORT
	// =========================================
	private void loadExecutedTests() {
		File executedFile = new File(runFolder, "TC_Executed.csv");
		if (!executedFile.exists())
			return;
		try (BufferedReader br = new BufferedReader(new FileReader(executedFile))) {
			br.readLine(); // skip header
			String line;
			while ((line = br.readLine()) != null) {
				String[] parts = line.split(",");
				if (parts.length >= 2) {
					alreadyExecuted.add((parts[0] + "#" + parts[1]).toLowerCase());
				}
			}
			PWLog.info("Loaded " + alreadyExecuted.size() + " previously executed tests");
		} catch (IOException e) {
			PWLog.error("Error loading executed tests: " + e.getMessage());
		}
	}

	private void ensureCsvHeader() {
		File csvFile = new File(runFolder, "TC_Executed.csv");
		if (!csvFile.exists() || csvFile.length() == 0) {
			try (PrintWriter out = new PrintWriter(new FileWriter(csvFile, true))) {
				out.println("TestName,MethodName,Status,Date,StartTime,EndTime,ExecTime,ExMsg");
			} catch (IOException e) {
				PWLog.error("Error creating CSV header: " + e.getMessage());
			}
		}
	}

	// =========================================
	// SUITE FINISH
	// =========================================
	@Override
	public void onFinish(ISuite suite) {
		System.out.println("\n=====================================================");
		System.out.println("Execution Summary");
		System.out.println("=====================================================");
		System.out.println("Total Tests : " + totalTests);
		System.out.println("Passed      : " + passed);
		System.out.println("Failed      : " + failed);
		System.out.println("Skipped     : " + skipped);
		System.out.println("=====================================================\n");
		PWLog.info("Execution Finished for Suite: " + suite.getName());
		PWLog.close();
	}
}// EOF
