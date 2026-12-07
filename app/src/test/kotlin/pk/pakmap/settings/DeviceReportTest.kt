package pk.pakmap.settings

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceReportTest {

    @Test
    fun `finds car data traces by whole word`() {
        assertTrue(DeviceReport.carRelated("com.coagent.canbus"))
        assertTrue(DeviceReport.carRelated("com.example.CanBusService"))
        assertTrue(DeviceReport.carRelated("[persist.sys.mcu.version]: [1.2]"))
        assertTrue(DeviceReport.carRelated("com.fyt.carinfo"))
    }

    @Test
    fun `ignores everyday words that only contain the letters`() {
        assertFalse(DeviceReport.carRelated("com.android.calendar.alerts.AlertService"))
        assertFalse(DeviceReport.carRelated("com.android.contacts"))
        assertFalse(DeviceReport.carRelated("com.android.browser.scanner"))
    }
}
