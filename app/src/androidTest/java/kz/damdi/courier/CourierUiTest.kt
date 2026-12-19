package kz.damdi.courier

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import kz.damdi.courier.core.*
import org.junit.*

class CourierUiTest {
    @get:Rule val compose=createAndroidComposeRule<ComponentActivity>()
    @Test fun offerActionsRequireArmingAndBlockRepeatTaps(){
        val armed=androidx.compose.runtime.mutableStateOf(false)
        val busy=androidx.compose.runtime.mutableStateOf(false)
        val answers=mutableListOf<Boolean>()
        compose.setContent{
            Theme(false){
                Stack{OfferActions(armed.value,busy.value){answers.add(it);busy.value=true}}
            }
        }
        val take=compose.onNodeWithText(compose.activity.getString(R.string.take))
        val decline=compose.onNodeWithText(compose.activity.getString(R.string.decline))
        take.assertIsNotEnabled()
        compose.runOnIdle{armed.value=true}
        take.performClick()
        decline.assertIsNotEnabled()
        compose.runOnIdle{busy.value=false}
        decline.performClick()
        compose.runOnIdle{Assert.assertEquals(listOf(true,false),answers)}
    }
    @Test fun pickupRequiresConfirmation(){
        var picked=false
        compose.setContent{Theme(false){Confirm(R.string.confirm_pickup,{}){picked=true}}}
        compose.onNodeWithText(compose.activity.getString(R.string.no)).performClick()
        compose.runOnIdle{Assert.assertFalse(picked)}
        compose.onNodeWithText(compose.activity.getString(R.string.yes)).performClick()
        compose.runOnIdle{Assert.assertTrue(picked)}
    }
}
