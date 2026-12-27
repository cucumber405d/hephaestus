package de.ibikus.appa.hephaestus.bdd.steps.domain;

import static org.assertj.core.api.Assertions.assertThat;

import de.ibikus.appa.hephaestus.bdd.ScenarioContext;
import de.ibikus.appa.hephaestus.bdd.Settings;
import de.ibikus.appa.hephaestus.bdd.steps.compose.Commands;
import de.ibikus.appa.hephaestus.bdd.steps.wait.Timer;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import java.net.URI;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 07: users log in at Keycloak through the gateway (Authorization Code + PKCE) with a scripted browser, then use the
 * shop with the session cookie and the CSRF header; the services are also called directly inside the Compose network
 * (they publish no ports) to show which tokens they accept.
 */
public class SecuritySteps {

    private static final String KEYCLOAK = System.getProperty("bdd.url.keycloak", "http://localhost:8180");
    private static final String CURL_IMAGE = "curlimages/curl:8.11.1";
    private static final String TOKEN_ENDPOINT = "http://keycloak:8080/realms/hephaestus/protocol/openid-connect/token";
    private static final Pattern FORM_ACTION = Pattern.compile("action=\"([^\"]*)\"");
    private static final Pattern ACCESS_TOKEN = Pattern.compile("\"access_token\":\"([^\"]*)\"");

    private final ScenarioContext context;
    private final Commands commands;
    private final Map<String, Browser> browsers = new HashMap<>();
    private final Map<String, String> tokens = new HashMap<>();
    private String orderPath;
    private String networkAnswer;

    public SecuritySteps(ScenarioContext context, Commands commands) {
        this.context = context;
        this.commands = commands;
    }

    @Given("{word} has logged in through Keycloak")
    public void login(String user) {
        Browser browser = new Browser();
        browsers.put(user, browser);
        String base = context.baseUrl().toString();
        // 1. the gateway sends the browser to Keycloak, with a PKCE challenge (the verifier stays in the gateway)
        Response toKeycloak = browser.remember(browser.request().get(base + "/oauth2/authorization/keycloak"));
        String keycloakUrl = toKeycloak.header("Location");
        assertThat(keycloakUrl).as("login %s: redirect to Keycloak", user).startsWith(KEYCLOAK + "/realms/hephaestus/");
        assertThat(keycloakUrl).as("login %s: PKCE", user).contains("code_challenge_method=S256");
        // 2. Keycloak's login form
        Response form = browser.remember(browser.request().get(keycloakUrl));
        String page = form.asString();
        Matcher action = FORM_ACTION.matcher(page);
        assertThat(action.find())
                .as(
                        "login %s: a login form at Keycloak (%d): %s",
                        user, form.statusCode(), page.substring(0, Math.min(300, page.length())))
                .isTrue();
        // 3. the user types the password; Keycloak sends the browser back to the gateway with a code
        Response back = browser.remember(browser.request()
                .contentType(ContentType.URLENC)
                .formParam("username", user)
                .formParam("password", passwordOf(user))
                .formParam("credentialId", "")
                .post(action.group(1).replace("&amp;", "&")));
        String toGateway = back.header("Location");
        assertThat(toGateway)
                .as("login %s: Keycloak sends the browser back with a code", user)
                .startsWith(base + "/login/oauth2/code/keycloak?");
        // 4. the gateway redeems the code with the verifier and starts the session
        Response landed = browser.remember(browser.request().get(toGateway));
        assertThat(landed.statusCode())
                .as("login %s: gateway after the code", user)
                .isEqualTo(302);
        assertThat(landed.header("Location")).as("login %s: no error", user).doesNotContain("error");
        // the first page after the login hands out the XSRF-TOKEN cookie
        Response me = browser.remember(browser.request().get(base + "/me"));
        assertThat(me.jsonPath().getString("name")).as("login %s: /me", user).isEqualTo(user);
        assertThat(browser.cookie("XSRF-TOKEN"))
                .as("login %s: XSRF-TOKEN cookie", user)
                .isNotBlank();
    }

    @When("{word} calls GET {string}")
    public void userGets(String user, String path) {
        send(user, browser(user).request(), "GET", path);
    }

    @When("{word} calls GET {string} with header {string}")
    public void userGetsWithHeader(String user, String path, String header) {
        int colon = header.indexOf(':');
        send(
                user,
                browser(user)
                        .request()
                        .header(
                                header.substring(0, colon).strip(),
                                header.substring(colon + 1).strip()),
                "GET",
                path);
    }

    @When("{word} places an order for {int} {string}")
    public void userOrders(String user, int quantity, String sku) {
        Response response = send(user, csrf(user, orderBody(user, quantity, sku)), "POST", "/api/orders");
        if (response.statusCode() == 201) {
            orderPath = URI.create(response.header("Location")).getPath();
        }
    }

    @When("{word} places an order for {int} {string} without the CSRF header")
    public void userOrdersWithoutCsrf(String user, int quantity, String sku) {
        send(user, orderBody(user, quantity, sku), "POST", "/api/orders");
    }

    @When("{word} posts {string} to {string}")
    public void userPosts(String user, String body, String path) {
        send(
                user,
                csrf(user, browser(user).request().contentType(ContentType.JSON).body(body)),
                "POST",
                path);
    }

    @When("{word} opens the order")
    public void userOpensOrder(String user) {
        assertThat(orderPath).as("an order was placed in this scenario").isNotNull();
        send(user, browser(user).request(), "GET", orderPath);
    }

    @Then("the order is {word} for {word}")
    public void orderStatusFor(String status, String user) {
        userOpensOrder(user);
        assertThat(context.lastResponse().jsonPath().getString("status"))
                .as("order %s", orderPath)
                .isEqualTo(status);
    }

    @Then("the availability of {string} is {int} for {word}")
    public void availabilityFor(String sku, int available, String user) {
        userGets(user, "/api/orders/availability/" + sku);
        assertThat(context.lastResponse().jsonPath().getInt("available"))
                .as("availability of %s", sku)
                .isEqualTo(available);
    }

    @When("{word} logs out")
    public void logout(String user) {
        send(user, csrf(user, browser(user).request()), "POST", "/logout");
    }

    @Given("a token for {word} from the client {string}")
    public void userToken(String user, String client) {
        tokens.put(
                user,
                token(
                        "-d",
                        "grant_type=password",
                        "-d",
                        "client_id=" + client,
                        "-d",
                        "username=" + user,
                        "-d",
                        "password=" + passwordOf(user)));
    }

    @Given("Ordering's service token from the client credentials grant")
    public void serviceToken() {
        tokens.put(
                "service", token("-u", "ordering:ordering-secret-local-only", "-d", "grant_type=client_credentials"));
    }

    @When("{string} is called inside the Compose network without a token")
    public void networkGet(String url) {
        networkAnswer = inNetwork("-o", "/dev/null", "-w", "%{http_code}", url);
    }

    @When("a reservation is posted to {string} inside the Compose network with the {word} token")
    public void networkReserve(String url, String who) {
        String reservation = "{\"orderId\":\"00000000-0000-4000-8000-0000000000e2\",\"lines\":"
                + "[{\"sku\":\"HAMMER-01\",\"quantity\":1}]}";
        networkAnswer = networkPost(url, who, reservation);
    }

    @When("an order is posted to {string} inside the Compose network with the {word} token")
    public void networkOrder(String url, String who) {
        networkAnswer = networkPost(url, who, "{\"lines\":[{\"sku\":\"ANVIL-01\",\"quantity\":1}]}");
    }

    @Then("the answer inside the network is {int}")
    public void networkAnswerIs(int status) {
        assertThat(networkAnswer).as("HTTP status inside the Compose network").isEqualTo(Integer.toString(status));
    }

    private Response send(String user, RequestSpecification spec, String method, String path) {
        Browser browser = browser(user);
        Timer.Timed<Response> timed =
                Timer.time(() -> spec.baseUri(context.baseUrl().toString()).request(method, path));
        browser.remember(timed.value());
        context.remember(timed.value(), timed.duration());
        return timed.value();
    }

    private RequestSpecification orderBody(String user, int quantity, String sku) {
        return browser(user)
                .request()
                .contentType(ContentType.JSON)
                .body("{\"lines\":[{\"sku\":\"%s\",\"quantity\":%d}]}".formatted(sku, quantity));
    }

    private RequestSpecification csrf(String user, RequestSpecification spec) {
        return spec.header("X-XSRF-TOKEN", browser(user).cookie("XSRF-TOKEN"));
    }

    /** The demo passwords of 07-security/keycloak/hephaestus-realm.json. */
    private static String passwordOf(String user) {
        return user + "-local-learning-only";
    }

    private Browser browser(String user) {
        return browsers.computeIfAbsent(user, u -> new Browser());
    }

    private String token(String... curlArgs) {
        List<String> args = new ArrayList<>(List.of(curlArgs));
        args.add(TOKEN_ENDPOINT);
        String out = inNetwork(args.toArray(String[]::new));
        Matcher m = ACCESS_TOKEN.matcher(out);
        assertThat(m.find())
                .as("an access token from Keycloak; answer: %s", out)
                .isTrue();
        return m.group(1);
    }

    private String networkPost(String url, String who, String body) {
        String token = tokens.get(who);
        assertThat(token).as("a %s token was fetched in this scenario", who).isNotNull();
        // the body goes through stdin (-d @-): see Commands.run
        return inNetworkWithInput(
                body,
                "-o",
                "/dev/null",
                "-w",
                "%{http_code}",
                "-X",
                "POST",
                "-H",
                "Authorization: Bearer " + token,
                "-H",
                "Content-Type: application/json",
                "-d",
                "@-",
                url);
    }

    /** curl in a container on the Compose network, where the services are reachable by name. */
    private String inNetwork(String... curlArgs) {
        return inNetworkWithInput(null, curlArgs);
    }

    private String inNetworkWithInput(String stdin, String... curlArgs) {
        List<String> argv = new ArrayList<>(List.of(
                "docker",
                "run",
                "--rm",
                "-i",
                "--network",
                Settings.current().composeProject() + "_default",
                CURL_IMAGE,
                "-s"));
        argv.addAll(List.of(curlArgs));
        Commands.Result result = commands.run(argv, Duration.ofSeconds(60), stdin);
        return result.out().strip();
    }
}
