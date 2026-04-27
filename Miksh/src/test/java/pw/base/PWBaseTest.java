package pw.base;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLConnection;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.stream.Stream;

import javax.swing.JOptionPane;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;

import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.xssf.usermodel.XSSFCell;
import org.apache.poi.xssf.usermodel.XSSFRow;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.testng.ITestContext;
import org.testng.ITestResult;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.AfterSuite;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.BeforeSuite;
import org.testng.annotations.Listeners;
import org.testng.annotations.Optional;
import org.testng.annotations.Parameters;
import org.testng.annotations.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.Video;
import com.microsoft.playwright.options.WaitUntilState;

import ai.FailureContext;
import ai.PWActions;
import io.qameta.allure.Allure;
import listener.PWExecutionController;
import pw.utils.PWEmail;
import pw.utils.PWLog;
import pw.utils.PWUtilities;

/**
 * Author Tapan, Feb 26
 * 
 */
@Listeners({ PWExecutionController.class, io.qameta.allure.testng.AllureTestNg.class })
public abstract class PWBaseTest {
	protected Playwright playwright;
	protected Browser browser;
	protected BrowserContext context;
	private static ThreadLocal<Page> page = new ThreadLocal<>();
	public static Map<String, String> mapExcel = new HashMap<>();
	String currDir = System.getProperty("user.dir") + "\\"; // FW dir
	protected Map<String, Map<String, String>> excelDataCache = new HashMap<>();
	private static final ThreadLocal<Integer> totalTestCases = ThreadLocal.withInitial(() -> 0);
	private String jenEnv = "", jenSendEmail = "", jenRerun = "";// Jenkins related variables
	private String reportTime;
	private String execSuiteName;
	public static Map<String, String> mapAllVariables = new HashMap<>();
	static String ts;
	private static final String AUTH_FOLDER = "src/test/resources/auth/";
	// AI
	private static ThreadLocal<FailureContext> failureContext = ThreadLocal.withInitial(FailureContext::new);
	private static boolean jenAIExecutionMode = true;
	private static ThreadLocal<String> currentClassName = new ThreadLocal<>();

	//
	protected void launchBrowser(String browserName, Method method, Map<String, String> dataMap) {
		TestMeta meta = null;
		Class<?> testClass = method.getDeclaringClass();
		// 🔹 Annotation resolution (method > class)
		if (method.isAnnotationPresent(TestMeta.class)) {
			meta = method.getAnnotation(TestMeta.class);
		} else if (testClass.isAnnotationPresent(TestMeta.class)) {
			meta = testClass.getAnnotation(TestMeta.class);
		}
		String remoteIP = mapAllVariables.get("remoteIP");
		String hideBrowser = mapAllVariables.get("hideBrowser").trim();
		String recordVideo = mapAllVariables.get("recordVideo").trim();
		String baseUrl = mapAllVariables.get("url").trim();
		String useProxy = PWUtilities.getConfigValue("config.properties", "useProxy");
		String debugMode = mapAllVariables.get("debugMode");
		try {
			playwright = Playwright.create();
			BrowserType browserType;
			switch (browserName.toLowerCase()) {
			case "firefox":
				browserType = playwright.firefox();
				break;
			case "chrome":
			case "chromium":
				browserType = playwright.chromium();
				break;
			default:
				// throw new IllegalArgumentException("Unsupported browser: " + browserName);
				System.out.println("No Browser Parameter passed : " + browserName);
				return;
			}
			BrowserType.LaunchOptions launchOptions = new BrowserType.LaunchOptions()
					.setHeadless(hideBrowser.equalsIgnoreCase("Y")).setChannel("chrome").setArgs(Arrays
							.asList("--start-maximized", "--disable-dev-shm-usage", "--no-sandbox", "--disable-gpu"));
			if ("true".equalsIgnoreCase(useProxy)) {
				launchOptions.setProxy(new com.microsoft.playwright.options.Proxy("http://127.0.0.1:8888"));
			}
			if ("Y".equalsIgnoreCase(debugMode)) {
				launchOptions.setSlowMo(8000);
			}
			if (remoteIP != null && remoteIP.length() > 5) {
				browser = browserType.connect(remoteIP);
			} else {
				browser = browserType.launch(launchOptions);
			}
			// 🔹 Context configuration
			Browser.NewContextOptions contextOptions = new Browser.NewContextOptions().setIgnoreHTTPSErrors(true)
					.setViewportSize(null); // 1920, 1080);
			if (recordVideo.equalsIgnoreCase("Y")) {
				contextOptions.setRecordVideoDir(Paths.get("target/videos"));
			}
			boolean requiresAuth = meta != null && meta.user() != UserType.NONE;
			Path authPath = null;
			if (requiresAuth) {
				String userName = dataMap.get("user").replaceAll("[^a-zA-Z0-9]", "_");
				authPath = Paths.get(AUTH_FOLDER + userName + ".json");
				if (Files.exists(authPath)) {
					contextOptions.setStorageStatePath(authPath);
				}
			}
			// 🔹 Create context & page
			context = browser.newContext(contextOptions);
			page.set(context.newPage());
			// AI
			context.onConsoleMessage(msg -> {
				String log = msg.type() + " : " + msg.text();
				PWBaseTest.getFailureContext().addConsoleLog(log);
			});
			context.onResponse(response -> {
				if (response.status() >= 400) {
					String api = response.url() + " : " + response.status();
					PWBaseTest.getFailureContext().addFailedApi(api);
				}
			});
			//
//			String finalUrl = baseUrl;
//			if (meta != null && meta.navPath() != null && !meta.navPath().isEmpty()) {
//				finalUrl = joinUrl(baseUrl, meta.navPath());
//			}
//			// 🔹 Navigate first
 //OG	getPage().navigate(finalUrl, new Page.NavigateOptions().setWaitUntil(WaitUntilState.NETWORKIDLE));
//		 
//
//			// 🔹 If authentication required
//			if (requiresAuth) {
//				boolean loggedIn = false;
//				if (meta.navPath() != null && !meta.navPath().isEmpty()) {
//					loggedIn = getPage().url().contains(meta.navPath());
//				}
//				if (!loggedIn) {
//					performLogin(meta.user(), dataMap);
//					if (meta != null && meta.navPath() != null && !meta.navPath().isEmpty()) {
//						getPage().navigate(finalUrl,
//								new Page.NavigateOptions().setWaitUntil(WaitUntilState.NETWORKIDLE));
//					}
//					// ensure redirect after login
//					if (meta.navPath() != null && !meta.navPath().isEmpty()) {
//						PWActions.waitForURL("**" + meta.navPath() + "**", "Wait for navigation to " + meta.navPath());
//					}
//					context.storageState(new BrowserContext.StorageStateOptions().setPath(authPath));
//				}
			
			Page page = getPage();

			// Build URL
			String finalUrl = baseUrl;
			if (meta != null && meta.navPath() != null && !meta.navPath().isEmpty()) {
			    finalUrl = joinUrl(baseUrl, meta.navPath());
			}

			// 🔹 Navigate first
			page.navigate(finalUrl, new Page.NavigateOptions()
			        .setWaitUntil(WaitUntilState.DOMCONTENTLOADED)
			        .setTimeout(60000));

			// 🔹 If authentication required
			if (requiresAuth) {
			    boolean loggedIn = false;

			    if (meta.navPath() != null && !meta.navPath().isEmpty()) {
			        loggedIn = page.url().contains(meta.navPath());
			    }

			    if (!loggedIn) {
			        performLogin(meta.user(), dataMap);

			        // 🔹 Navigate again AFTER login (FIXED)
			        if (meta.navPath() != null && !meta.navPath().isEmpty()) {
			            page.navigate(finalUrl, new Page.NavigateOptions()
			                    .setWaitUntil(WaitUntilState.DOMCONTENTLOADED)
			                    .setTimeout(60000));
			        }

			        // 🔹 Wait for correct page
			        if (meta.navPath() != null && !meta.navPath().isEmpty()) {
			            page.waitForURL("**" + meta.navPath() + "**");
			        }

			        context.storageState(new BrowserContext.StorageStateOptions().setPath(authPath));
			    }
		 
			
			
			
			
			
			
			
			
			
			
			
			
			
			
			
			
			
			
			
			
			
			
			
			
			
			
			
			
			}
		} catch (Exception e) {
			System.out.println("Browser Error: " + e.getMessage());
			e.printStackTrace();
			throw new RuntimeException(e);
		}
	}

	private String joinUrl(String baseUrl, String path) {
		if (baseUrl.endsWith("/") && path.startsWith("/")) {
			return baseUrl + path.substring(1);
		}
		if (!baseUrl.endsWith("/") && !path.startsWith("/")) {
			return baseUrl + "/" + path;
		}
		return baseUrl + path;
	}

//	private void performLogin(UserType userType, Map<String, String> dataMap) {
//	    String baseUrl = mapAllVariables.get("url");
//	    String reportName = mapAllVariables.get("reportName").toLowerCase();
//	    boolean loginsuccess = false;
//
//	    for (int attempt = 1; attempt <= 3; attempt++) {
//	        switch (userType) {
//
//	        case ADMIN:
//	            if (reportName.contains("macs")) {
//	                PWActions.navigate(baseUrl + " ", "Open Login Page");
//	                PWActions.waitFor("//input[@placeholder='Username']", "Wait for Username field", 5000);
//	                PWActions.fill("//input[@placeholder='Username']", dataMap.get("user"), "Enter Admin user Name");
//	                PWActions.fill("//input[@placeholder='Password']", dataMap.get("password"), "Enter Admin password");
//	                PWActions.click(" //button[contains(text(),'Sign In')]", "Click on Login button");
//	              
//	                loginsuccess = true;
//	            } else {
//	                PWActions.navigate(baseUrl + "", "Open Login Page");
//	                PWActions.waitFor("//input[@placeholder='Username']", "Wait for Username field", 5000);
//	                PWActions.fill("//input[@placeholder='Username']", dataMap.get("user"), "Enter Admin user Name");
//	                PWActions.fill("//input[@placeholder='Password']", dataMap.get("password"), "Enter Admin password");
//	                PWActions.click(" //button[contains(text(),'Sign In')]", "Click on Login button");
//	                
// 
//	                PWActions.click("//span[contains(text(),'Admin')]", "Click on Admin Tab");
//	                PWActions.fill("id=UserEmail", dataMap.get("user"), "Enter Admin user Name");
//	                PWActions.fill("id=Password", dataMap.get("password"), "Enter Password");
//	                PWActions.click("//div[@class='Admin_Sign_In']//button", "Click on Sign In Button");
//	                PWActions.waitFor("text=Employee Attrition", "Wait for Employee Attrition text", 5000);
//	                loginsuccess = true;
//	            }
//	            break;
//
//	        default:
//	            throw new IllegalArgumentException("Unsupported user type");
//	        }
//
//	        if (loginsuccess)
//	            return;
//
//	        System.out.println("Login attempt failed. Retrying: " + attempt);
//	    }
//
//	    throw new RuntimeException("Login failed after 3 attempts.");
//	}
	
	private void performLogin(UserType userType, Map<String, String> dataMap) {

	    String baseUrl = mapAllVariables.get("url");
	    String reportName = mapAllVariables.get("reportName").toLowerCase();

	    switch (userType) {

	    case ADMIN:

	        // ✅ Open login page only once
	        PWActions.navigate(baseUrl, "Open Login Page");

	        // ✅ Wait for login fields
	        PWActions.waitFor("//input[@placeholder='Username']", "Wait for Username field", 10000);

	        // ✅ Enter credentials
	        PWActions.fill("//input[@placeholder='Username']", dataMap.get("user"), "Enter Admin user Name");
	        PWActions.fill("//input[@placeholder='Password']", dataMap.get("password"), "Enter Admin password");

	        // ✅ Fix: removed leading space in XPath
	        PWActions.click("//button[contains(text(),'Sign In')]", "Click on Login button");

	        return;

	    default:
	        throw new IllegalArgumentException("Unsupported user type");
	    }
	}

	
	
	
	// Page getter
	public static Page getPage() {
		return page.get();
	}

	protected void closeContext() {
		if (context != null) {
			context.close();
			context = null;
		}
	}

	protected void closeBrowser() {
		if (browser != null) {
			browser.close();
			playwright.close();
			browser = null;
		}
	}

	@BeforeSuite(alwaysRun = true)
	public void BeforeSuiteBase() {
		try {
			deleteStorageFiles();
			ts = System.getProperty("timestamp");
			reportTime = ts;
			Map<String, String> allSuiteParam = PWExecutionController.SUITE_PARAMS;
			// Load all parameters automatically
			readSettingsExcel(allSuiteParam);
			mapExcel.put("executionRunTime", reportTime);
			mapExcel.put("suiteName", PWExecutionController.SUITE_PARAMS.get("suiteFileName"));
			mapAllVariables.putAll(mapExcel);
			for (Map.Entry<String, String> entry : allSuiteParam.entrySet()) {
				if (entry.getValue() != null && !entry.getValue().trim().isEmpty()) {
					mapAllVariables.put(entry.getKey(), entry.getValue().trim());
				}
			}
			// Now get XmlSuite safely from listener
			// Read settings excel (now use mapAllVariables instead of xmlTest)
			String reportFolderName = mapAllVariables.get("reportFolderName");
			String holdNewData = mapAllVariables.get("holdNewData");
			if (holdNewData.length() > 0 && (!"N".equals(holdNewData))) {
				PWUtilities.getExecutionID();
			} else {
				Files.deleteIfExists(Path.of("data", "addmaster.properties"));
			}

			String jenrerun = System.getenv("jenrerun") == null ? "" : System.getenv("jenrerun");
			if ("NotRunTC".equalsIgnoreCase(jenrerun)) {
				jenRerun = "NotRunTC";
			} else {
				PWUtilities.writeToPropsFile("data\\TS_Executed.properties", mapExcel.get("suiteName"),
						reportFolderName + reportTime + "-" + mapExcel.get("suiteName"));
			}
//			createAllureEnvironmentFile();
		} catch (Exception e) {
			System.err.println("❌ Error in Before Suite: " + e.getMessage());
			e.printStackTrace();
			throw new RuntimeException(e);
		}
	}

	@AfterSuite(alwaysRun = true)
	@Parameters({ "sendEmail" })
	public void tearDown(@Optional("") String sendEmail) {
		String reportFolderName = mapAllVariables.get("reportFolderName");
		if (jenSendEmail.equalsIgnoreCase("Y")) {
			sendEmail = "Y";
		}
		if (sendEmail.equalsIgnoreCase("Y")) {
			PWEmail.SendEmail();
		}
		if (jenRerun.equalsIgnoreCase("Y")) {
			PWUtilities.writeToPropsFile("data\\TS_Executed.properties", execSuiteName,
					reportFolderName + reportTime + "-" + execSuiteName);
		}
	}

//Method method,
	@BeforeMethod(alwaysRun = true)
	public void BeforeMethodBase(ITestContext context, Method method, Object[] testData) {
		String className = method.getDeclaringClass().getSimpleName();
		PWBaseTest.setCurrentClassName(className);
		failureContext.set(new FailureContext());
		String deviceName = context.getCurrentXmlTest().getParameter("deviceName");
		if (deviceName == null) {
			deviceName = mapAllVariables.get("deviceName");
		}
		Map<String, String> dataMap = null;
		if (testData != null) {
			for (Object obj : testData) {
				if (obj instanceof Map) {
					dataMap = (Map<String, String>) obj;
					break;
				}
			}
		}
		launchBrowser(deviceName, method, dataMap);
//		PWLog.resetStepCounter(Integer.parseInt(mapAllVariables.get("SkipCount")));
		// AI
		PWBaseTest.clearFailureContext();
	}

	/**
	 * Loads all the settings required for the driver
	 */
	private void readSettingsExcel(Map<String, String> allSuitePara) {
		String excelName = allSuitePara.get("excelName");
		try {
			String jenEnv = System.getenv("jenenv");
			if (jenEnv == null)
				jenEnv = "";
			String jenSendEmail = System.getenv("minopsendemail");
			if (jenSendEmail == null)
				jenSendEmail = "";
			if (jenSendEmail.length() > 1)
				System.out.println("Email Send : " + jenSendEmail + "," + jenEnv);
			int ienv = 1;
			if (jenEnv.equalsIgnoreCase("stage")) {
				ienv = 2; // Stage environment
			}
			if (jenEnv.equalsIgnoreCase("prod")) {
				ienv = 3; // Stage environment
			}
			if (verifyInputfile(currDir + "data\\Project.xlsx") == false) {
				System.out.println("Configuration file not found, Can't continue...");
				infoBox("Configuration file not found, Can't continue...", "Error.");
				throw new Exception("Configuration missing...");
			}
			if (verifyInputfile(currDir + "data\\" + excelName + "TestData.xlsm") == false) {
				System.out.println("Project test data file not found, Can't continue...");
				infoBox("Project file not found, Can't continue...", "Error.");
				throw new Exception("Configuration missing...");
			}
			try (FileInputStream fis = new FileInputStream(currDir + "data\\" + excelName + "TestData.xlsm");
					XSSFWorkbook workbook = new XSSFWorkbook(fis)) {
				XSSFSheet sheet = workbook.getSheetAt(workbook.getSheetIndex("settings"));
				for (int row = 1; row <= sheet.getLastRowNum(); row++) {
					String key = getSafeCellValue(sheet, row, 0); // first column = key
					if (key.isEmpty())
						break;
					String value = getSafeCellValue(sheet, row, ienv);
					// Step 2: Read all key-value pairs
					mapExcel.put(key, value);
				}
			} catch (Exception e) {
				throw new RuntimeException(e);
			}
		} catch (Exception e) {
			throw new RuntimeException("Fatal Error while reading Excel Settings. Aborting execution.", e);
		}
	}

	/**
	 * This function verifies file exist on the given path
	 * 
	 */
	private boolean verifyInputfile(String filename) {
		try {
			File file = new File(filename);
			if (file.exists()) {
				return true;
			}
		} catch (Exception e) {
			System.out.println("File does not exist: " + filename);
		}
		return false;
	}

	/**
	 * @param infoMessage
	 * @param titleBar
	 */
	private void infoBox(String infoMessage, String titleBar) {
		JOptionPane.showMessageDialog(null, infoMessage, "InfoBox: " + titleBar, JOptionPane.INFORMATION_MESSAGE);
	}

	/**
	 * Tapan, 12/12/2021
	 * 
	 * @param cellIndex
	 * @param iRow
	 * @return
	 */
	private String getSafeCellValue(XSSFSheet sheet, int rowIndex, int colIndex) {
		try {
			XSSFRow row = sheet.getRow(rowIndex);
			if (row == null)
				return "";
			XSSFCell cell = row.getCell(colIndex);
			if (cell == null)
				return "";
			if (cell.getCellType() == CellType.BLANK)
				return "";
			return cell.toString().trim().replaceAll("\\.0$", "");
		} catch (Exception e) {
			return "";
		}
	}

	private void analyzeTestNGXml(String xmlName) {
		System.out.println("🧾 Starting TestNG XML Analysis...");
		try {
			File xmlFile = new File(xmlName);
			DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
			DocumentBuilder builder = factory.newDocumentBuilder();
			Document doc = builder.parse(xmlFile);
			doc.getDocumentElement().normalize();
			NodeList testList = doc.getElementsByTagName("test");
			int totalTests = testList.getLength();
			int classCount = 0;
			int totalEnabledMethods = 0;
			int totalDisabledMethods = 0;
			for (int i = 0; i < testList.getLength(); i++) {
				Element testElement = (Element) testList.item(i);
				// ---------------- GROUP FILTERS ----------------
				Set<String> includedGroups = new HashSet<>();
				Set<String> excludedGroups = new HashSet<>();
				NodeList groupNodes = testElement.getElementsByTagName("groups");
				if (groupNodes.getLength() > 0) {
					Element groupsElement = (Element) groupNodes.item(0);
					NodeList runNodes = groupsElement.getElementsByTagName("run");
					if (runNodes.getLength() > 0) {
						Element runElement = (Element) runNodes.item(0);
						NodeList includeGroups = runElement.getElementsByTagName("include");
						for (int g = 0; g < includeGroups.getLength(); g++) {
							includedGroups.add(((Element) includeGroups.item(g)).getAttribute("name"));
						}
						NodeList excludeGroups = runElement.getElementsByTagName("exclude");
						for (int g = 0; g < excludeGroups.getLength(); g++) {
							excludedGroups.add(((Element) excludeGroups.item(g)).getAttribute("name"));
						}
					}
				}
				// ---------------- CLASSES ----------------
				NodeList classList = testElement.getElementsByTagName("class");
				classCount += classList.getLength();
				for (int j = 0; j < classList.getLength(); j++) {
					Element classElement = (Element) classList.item(j);
					String className = classElement.getAttribute("name");
					try {
						Class<?> clazz = Class.forName(className);
						Method[] methods = clazz.getDeclaredMethods();
						int enabledInClass = 0;
						int disabledInClass = 0;
						for (Method method : methods) {
							if (!method.isAnnotationPresent(Test.class)) {
								continue;
							}
							Test testAnnotation = method.getAnnotation(Test.class);
							if (!testAnnotation.enabled()) {
								disabledInClass++;
								continue;
							}
							String[] methodGroups = testAnnotation.groups();
							boolean matchesGroup = true;
							// include groups
							if (!includedGroups.isEmpty()) {
								matchesGroup = Arrays.stream(methodGroups).anyMatch(includedGroups::contains);
							}
							// exclude groups override
							if (matchesGroup && !excludedGroups.isEmpty()) {
								if (Arrays.stream(methodGroups).anyMatch(excludedGroups::contains)) {
									matchesGroup = false;
								}
							}
							if (matchesGroup) {
								enabledInClass++;
							}
						}
						totalEnabledMethods += enabledInClass;
						totalDisabledMethods += disabledInClass;
					} catch (ClassNotFoundException e) {
						System.err.println("❌ Could not load class: " + className);
					}
				}
			}
			totalTestCases.set(totalDisabledMethods);
			// ---------------- SUMMARY ----------------
			System.out.println("\n🔍 TestNG Suite Analysis Summary:");
			System.out.println("• Total <test> tags: " + totalTests);
			System.out.println("• Total classes: " + classCount);
			System.out.println("• Total enabled tests (after group filter): " + totalEnabledMethods);
			System.out.println("• Total disabled tests: " + totalDisabledMethods);
		} catch (Exception e) {
			System.err.println("❌ Failed to analyze testng.xml: " + e.getMessage());
		}
	}

	protected Map<String, String> GetExcelRow(String tcid, String excelName, String sheetName) {
		String temp = mapAllVariables.get("excelName");
		if (excelName == null || excelName.isEmpty())
			excelName = temp;
		String testEnv = mapAllVariables.get("testenv");
		if (testEnv == null || testEnv.isEmpty()) {
			throw new RuntimeException("Failed to get the environment information");
		}
		String cacheKey = tcid + "|" + excelName + "|" + sheetName + "|" + testEnv;
		// 1️⃣ Check cache
		if (excelDataCache.containsKey(cacheKey)) {
			return excelDataCache.get(cacheKey);
		}
		String filePath = "data\\" + excelName + "TestData.xlsm";
		try (FileInputStream fis = new FileInputStream(filePath); XSSFWorkbook workbook = new XSSFWorkbook(fis)) {
			XSSFSheet sheet = workbook.getSheet(sheetName);
			if (sheet == null) {
				throw new RuntimeException("Sheet not found: " + sheetName);
			}
			XSSFRow headerRow = sheet.getRow(0);
			int colCount = headerRow.getLastCellNum();
			List<String> headers = new ArrayList<>();
			// Normalize environment prefix
			String envPrefix = testEnv.toLowerCase() + "_";
			// 2️⃣ Process headers with strict env filtering
			for (int i = 0; i < colCount; i++) {
				String rawHeader = headerRow.getCell(i).getStringCellValue().trim().toLowerCase();
				if (!rawHeader.contains("_")) {
					// Normal column → always include
					headers.add(rawHeader);
				} else if (rawHeader.startsWith(envPrefix)) {
					// Matching environment column → strip prefix
					headers.add(rawHeader.substring(envPrefix.length()));
				} else {
					// Different environment encountered → stop further reading
					break;
				}
			}
			// 3️⃣ Find TCID row
			for (int i = 1; i <= sheet.getLastRowNum(); i++) {
				XSSFRow row = sheet.getRow(i);
				if (row == null)
					continue;
				String currentTcid = row.getCell(0).getStringCellValue().trim();
				if (tcid.equals(currentTcid)) {
					Map<String, String> rowData = new HashMap<>();
					for (int j = 0; j < headers.size(); j++) {
						XSSFCell cell = row.getCell(j);
						String value = (cell == null) ? "" : cell.toString().trim();
						rowData.put(headers.get(j), value);
					}
					excelDataCache.put(cacheKey, rowData);
					return rowData;
				}
			}
			throw new RuntimeException("TCID not found: " + tcid);
		} catch (Exception e) {
			throw new RuntimeException("Failed to load Excel data", e);
		}
	}

	@AfterMethod(alwaysRun = true)
	public void tearDown(ITestResult result) throws IOException {
		int stepFailures = PWLog.getStepFailureCount();
		PWLog.getStepHistory().clear();
		try {
			Page currentPage = getPage();
			if (currentPage != null) {
				String recordVideo = mapExcel.get("recordVideo").trim();
				Video video = currentPage.video();
				// Close page first (this finalizes the recording)
				currentPage.close();
				if ("Y".equalsIgnoreCase(recordVideo) && video != null) {
					if (result.getStatus() == ITestResult.FAILURE) {
						try {
							Path videoFile = Paths.get("target/videos",
									result.getTestClass().getName() + "_" + result.getMethod().getMethodName() + "_"
											+ Thread.currentThread().getId() + ".webm");
							Files.createDirectories(videoFile.getParent());
							video.saveAs(videoFile);
							Allure.addAttachment(result.getMethod().getMethodName() + " - Video", "video/webm",
									Files.newInputStream(videoFile), "webm");
						} catch (Exception e) {
							System.out.println("Video save failed: " + e.getMessage());
						}
					} else {
						// Delete video for passed tests
						video.delete();
					}
				}
				// Close context
				if (context != null) {
					context.close();
				}
				page.remove();
			}
		} finally {
			PWLog.clearStepContext();
		}
	}

	private void createAllureEnvironmentFile() {
		String resultsDir = System.getProperty("allure.results.directory");
		if (resultsDir == null)
			resultsDir = "target" + File.separator + "allure-results";
		Properties props = new Properties();
		props.setProperty("Environment", mapAllVariables.get("testenv"));
		props.setProperty("Browser", mapAllVariables.get("deviceName"));
		String tester = System.getProperty("user.name");
		props.setProperty("Tester", tester);
		props.setProperty("Suite", mapAllVariables.get("suiteName"));
		try (FileOutputStream fos = new FileOutputStream(resultsDir + "/environment.properties")) {
			props.store(fos, "Allure Environment");
		} catch (Exception e) {
			e.printStackTrace();
		}
	}

	public static void deleteStorageFiles() {
		Path authDir = Paths.get(AUTH_FOLDER);
		if (!Files.exists(authDir)) {
			return;
		}
		try (Stream<Path> files = Files.list(authDir)) {
			files.filter(path -> path.toString().endsWith(".json")).forEach(path -> {
				try {
					Files.delete(path);
//					System.out.println("Deleted storage file: " + path);
				} catch (IOException e) {
					System.out.println("Failed to delete: " + path);
				}
			});
		} catch (IOException e) {
			e.printStackTrace();
		}
	}

	// AI
	public static FailureContext getFailureContext() {
		return failureContext.get();
	}

	public static void clearFailureContext() {
		failureContext.remove();
	}

	//
	public static boolean isAIImmediateMode() {
		return jenAIExecutionMode;
	}

	public static void setCurrentClassName(String className) {
		currentClassName.set(className);
	}

	public static String getCurrentClassName() {
		return currentClassName.get();
	}

	public static void testme() {
		try {
			URL url = new URL(
					"https://generativelanguage.googleapis.com/v1beta/models?key=AIzaSyDyMgKy_mRxAafaXFadLgr9pgULTNFSjMo");
			URLConnection conn = null;
			try {
				conn = url.openConnection();
			} catch (IOException e) {
				// TODO Auto-generated catch block
				e.printStackTrace();
			}
			conn.setConnectTimeout(30000);
			conn.setReadTimeout(30000);

			BufferedReader in = new BufferedReader(new InputStreamReader(conn.getInputStream()));
			String line;
			while ((line = in.readLine()) != null) {
				System.out.println(line);
			}
		} catch (IOException e) {
			// TODO Auto-generated catch block
			e.printStackTrace();
		}
//		in.close();

	}
}// EOF
