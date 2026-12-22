package com.eta.shadow;

import android.app.Application;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;

/** 写字依次试：节点、输入连接（都在观察者那边）、引擎粘贴。 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 36, application = Application.class)
public class ShadowToolsTypingTest {
    final List<JSONObject> sent = new ArrayList<>();
    String observer = "{\"ok\":false,\"code\":\"NO_EDITABLE\"}";
    ShadowTools tools;
    @Before public void setup() {
        tools = new ShadowTools("run:1", (port, json, timeout) -> {
            JSONObject request = new JSONObject(json); sent.add(request);
            return "settext".equals(request.optString("cmd")) ? observer : "{\"ok\":true,\"via\":\"paste\"}";
        });
        ReflectionHelpers.setField(tools, "mode", "hidden");
        ReflectionHelpers.setField(tools, "display", 7);
        ReflectionHelpers.setField(tools, "openedPackage", "com.tencent.mm");
    }
    private JSONObject type(JSONObject args) throws Exception {
        sent.clear();
        return new JSONObject((String) ReflectionHelpers.callInstanceMethod(tools, "run",
                ReflectionHelpers.ClassParameter.from(String.class, "screen_text"),
                ReflectionHelpers.ClassParameter.from(JSONObject.class, args)));
    }
    private String commands() {
        StringBuilder out = new StringBuilder();
        for (JSONObject request : sent) out.append(request.optString("cmd")).append(' ');
        return out.toString().trim();
    }

    @Test public void theObserverIsToldWhichAppSoItMayUseTheInputConnection() throws Exception {
        observer = "{\"ok\":true,\"verified\":true,\"via\":\"input_connection\"}";
        assertEquals("input_connection", type(new JSONObject().put("text", "你好")).getString("via"));
        assertEquals("settext", commands());
        assertEquals("com.tencent.mm", sent.get(0).getString("package"));
    }
    @Test public void withoutNodesOrAnInputConnectionTheEnginePastes() throws Exception {
        assertEquals("paste", type(new JSONObject().put("text", "你好")).getString("via"));
        assertEquals("settext paste", commands());
        assertTrue(sent.get(1).getBoolean("replace"));
        assertEquals("你好", sent.get(1).getString("text"));
    }
    @Test public void aNamedFieldThatIsMissingStaysAnError() throws Exception {
        assertEquals("NO_EDITABLE", type(new JSONObject().put("text", "x").put("view_id", "search")).getString("code"));
        assertEquals("NO_EDITABLE", type(new JSONObject().put("text", "x").put("index", 1)).getString("code"));
        assertEquals("settext", commands());
    }
    @Test public void aFieldThatRefusesDirectWritingIsPastedIntoOnlyOnceItHasTheCursor() throws Exception {
        observer = "{\"ok\":false,\"code\":\"SET_TEXT_REJECTED\",\"focused\":true}";
        assertTrue(type(new JSONObject().put("text", "x").put("index", 1)).getBoolean("ok"));
        observer = "{\"ok\":false,\"code\":\"SET_TEXT_REJECTED\",\"focused\":false}";
        assertEquals("SET_TEXT_REJECTED", type(new JSONObject().put("text", "x").put("index", 1)).getString("code"));
    }
    @Test public void appendingBlindGoesStraightToTheCursor() throws Exception {
        assertTrue(type(new JSONObject().put("text", "再加一句").put("append", true)).getBoolean("ok"));
        assertEquals("paste", commands());
        assertFalse(sent.get(0).optBoolean("replace"));
    }
}
