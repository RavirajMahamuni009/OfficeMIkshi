package pw.test.visionAi;

import java.lang.reflect.Method;
import java.util.Map;

import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

import pw.base.PWBaseTest;
import pw.base.TestMeta;
import pw.base.UserType;
import pw.pages.visionAi.UploadVideoPage;
import pw.pages.visionAi.VisionAI_LoginPage;
import pw.utils.PWLog;

public class UploadVideoTest extends PWBaseTest

{
	String sheetName = "UploadVideo";

	@TestMeta(user = UserType.ADMIN, navPath = "")
	@Test(dataProvider = "loginData", enabled = true, priority = 1, groups = { "Smoke" })
	public void M_689_VisionAi_Login_01(Method method, Map<String, String> testData) 
	{
		UploadVideoPage UploadVideoPage = new UploadVideoPage(getPage());
		String className = this.getClass().getSimpleName();

		System.out.println("Full Test Data: " + testData);

		String fileType = testData.get("videoname");
		String fileName = testData.get("url");
		String Filetext = testData.get("expectedtext");

		System.out.println("File Type: " + fileType);
		System.out.println("File Name: " + fileName);

		if (UploadVideoPage.Isdisplaydashboard()) {
			PWLog.Pass(className, "Dashboard displayed successfully");
		} else {
			PWLog.Fail(className, "Dashboard not displayed: " + PWBaseTest.getFailureContext().getErrorMessage());
		}

		if (UploadVideoPage.ClickONTeams()) {
			PWLog.Pass(className, "Clicked upload option");
		} else {
			PWLog.Fail(className, "Unable to click upload option");
		}

		if (UploadVideoPage.Uploadfile(fileName)) {
			PWLog.Pass(className, "Video uploaded successfully");
		} else {
			PWLog.Fail(className, "Video upload failed: " + PWBaseTest.getFailureContext().getErrorMessage());
		}
		if (UploadVideoPage.ClickOnCapture()) {
			PWLog.Pass(className, "Click on Capture ");
		} else {
			PWLog.Fail(className, "Not Click on Capture" + PWBaseTest.getFailureContext().getErrorMessage());
		}
		if (UploadVideoPage.ClickProccesedVideo()) {
			PWLog.Pass(className, " Processed and send question to video");
		} else {
			PWLog.Fail(className, "Not Processed and send question to video " + PWBaseTest.getFailureContext().getErrorMessage());
		}
		if (UploadVideoPage.CompareText(Filetext)) {
			PWLog.Pass(className, " Compare both text ");
		} else {
			PWLog.Fail(className, "Not  Compare both text" + PWBaseTest.getFailureContext().getErrorMessage());
		}

	 

	}

	@DataProvider(name = "loginData")
	public Object[][] loginData(Method method) {
		Map<String, String> rowData = GetExcelRow(method.getName(), "", sheetName);
		return new Object[][] { { rowData } };
	}
}// EOF
