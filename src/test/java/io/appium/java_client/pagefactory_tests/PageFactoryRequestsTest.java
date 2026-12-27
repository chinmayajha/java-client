/*
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * See the NOTICE file distributed with this work for additional
 * information regarding copyright ownership.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package io.appium.java_client.pagefactory_tests;

import com.google.gson.Gson;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import io.appium.java_client.android.AndroidDriver;
import io.appium.java_client.android.options.UiAutomator2Options;
import io.appium.java_client.pagefactory.AndroidFindBy;
import io.appium.java_client.pagefactory.AppiumFieldDecorator;
import io.appium.java_client.pagefactory.Widget;
import io.appium.java_client.support.FindBy;
import io.appium.java_client.support.PageFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.openqa.selenium.WebElement;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PageFactoryRequestsTest {
    private static final Gson GSON = new Gson();
    private static final Map<String, String> ELEMENT = Map.of("element-6066-11e4-a52e-4f735466cecf", "e1");

    private final List<String> requests = new CopyOnWriteArrayList<>();
    private final Page page = new Page();
    private HttpServer server;
    private volatile String context = "NATIVE_APP";

    public static class Row extends Widget {
        protected Row(WebElement element) {
            super(element);
        }

        public String text() {
            return getWrappedElement().getText();
        }
    }

    public static class Page {
        @FindBy(xpath = "//any")
        private WebElement element;
        @FindBy(xpath = "//any")
        private List<WebElement> elements;
        @FindBy(xpath = "//any")
        private Row row;
        @FindBy(xpath = "//any")
        private List<Row> rows;
        @AndroidFindBy(xpath = "//native")
        @FindBy(xpath = "//web")
        private WebElement hybridElement;
        @AndroidFindBy(xpath = "//native")
        @FindBy(xpath = "//web")
        private List<Row> hybridRows;
    }

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", this::handle);
        server.start();
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    private void handle(HttpExchange exchange) throws IOException {
        var request = exchange.getRequestMethod() + " "
                + exchange.getRequestURI().getPath().replace("/session/s1", "");
        var body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        Object value;
        switch (request) {
            case "POST /session":
                value = Map.of("sessionId", "s1", "capabilities", Map.of("platformName", "Android"));
                break;
            case "GET /context":
                value = context;
                break;
            case "POST /element":
            case "POST /elements":
                request += " " + GSON.fromJson(body, Map.class).get("value");
                value = request.startsWith("POST /elements") ? List.of(ELEMENT) : ELEMENT;
                break;
            default:
                value = "text";
                break;
        }
        requests.add(request);
        var bytes = GSON.toJson(Map.of("value", value)).getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json; charset=utf-8");
        exchange.sendResponseHeaders(200, bytes.length);
        try (var out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }

    private void openPage() throws IOException {
        var driver = new AndroidDriver(
                new URL("http://127.0.0.1:" + server.getAddress().getPort()), new UiAutomator2Options());
        PageFactory.initElements(new AppiumFieldDecorator(driver), page);
        requests.clear();
    }

    private void assertRequests(Runnable action, String... expected) {
        requests.clear();
        action.run();
        assertEquals(List.of(expected), requests);
    }

    @Test
    void doesNotAskForTheContextIfTheLocatorIsTheSameInAllContexts() throws IOException {
        openPage();

        assertRequests(() -> page.element.getText(), "POST /element //any", "GET /element/e1/text");
        assertRequests(() -> page.elements.size(), "POST /elements //any");
        assertRequests(() -> page.row.text(), "POST /element //any", "GET /element/e1/text");
        assertRequests(() -> page.rows.get(0).text(), "POST /elements //any", "GET /element/e1/text");
    }

    @Test
    void selectsTheLocatorOfTheCurrentContext() throws IOException {
        openPage();

        page.hybridElement.getText();
        page.hybridRows.get(0).text();
        assertTrue(requests.containsAll(List.of("POST /element //native", "POST /elements //native")));

        context = "WEBVIEW_1";
        page.hybridElement.getText();
        page.hybridRows.get(0).text();
        assertTrue(requests.containsAll(List.of("POST /element //web", "POST /elements //web")));
    }
}
