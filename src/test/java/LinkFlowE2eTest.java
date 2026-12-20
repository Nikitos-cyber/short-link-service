import org.apache.catalina.startup.Tomcat;
import org.junit.jupiter.api.*;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class LinkFlowE2eTest {

    private static final String DB_DIR_PROP = "e2e.db.dir";
    private static final String DB_FILE = "data.bin";
    private static final String COMPANY_URL = "https://click.ru";
    private static final int CODE_LENGTH = 6;

    // <a class="link-short" href="/aB3dE9">https://click.ru/aB3dE9</a>
    private static final Pattern SHORT_LINK = Pattern.compile(
            "class=\"link-short\"\\s+href=\"([^\"]*)\">\\s*("
                    + Pattern.quote(COMPANY_URL) + "/[A-Za-z0-9]{" + CODE_LENGTH + "})\\s*</a>");

    // hidden-поле link именно в форме удаления
    private static final Pattern DELETE_FORM = Pattern.compile(
            "action=\"/delete-link\"\\s+method=\"post\">\\s*"
                    + "<input type=\"hidden\" name=\"link\" value=\"([^\"]+)\"");

    private Tomcat tomcat;
    private Path dbDir;
    private String baseUrl;
    private HttpClient client;
    private String cookie;   // "UUID_COOKIE=..."

    @BeforeAll
    void startServer() throws Exception {
        dbDir = Files.createTempDirectory("links-e2e");

        System.setProperty(DB_DIR_PROP, dbDir.toString());
        System.setProperty("path.database.key", DB_DIR_PROP);
        System.setProperty("file.name.database", DB_FILE);
        System.setProperty("url.company", COMPANY_URL);
        System.setProperty("length.url", String.valueOf(CODE_LENGTH));

        Path tomcatBase = Files.createTempDirectory("tomcat");
        tomcat = new Tomcat();
        tomcat.setBaseDir(tomcatBase.toString());
        tomcat.setPort(0);
        tomcat.getConnector();
        tomcat.getHost().setAutoDeploy(false);

        Path webappDir = Paths.get("src/main/webapp").toAbsolutePath();
        tomcat.addWebapp("", webappDir.toString());   // AppInitializer сам поднимет Spring

        tomcat.start();
        baseUrl = "http://localhost:" + tomcat.getConnector().getLocalPort();
    }

    @AfterAll
    void stopServer() throws Exception {
        if (tomcat != null) {
            tomcat.stop();       // закрывает Spring-контекст, срабатывает @PreDestroy у DAO
            tomcat.destroy();
        }
        for (String p : new String[]{DB_DIR_PROP, "path.database.key", "file.name.database",
                "url.company", "length.url"}) {
            System.clearProperty(p);
        }
        assertThat(dbDir.resolve(DB_FILE)).exists();
    }

    @BeforeEach
    void newClient() {
        cookie = null;   // новый пользователь
        client = HttpClient.newBuilder()
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
    }

    @Test
    void rootRedirectsToHome() throws Exception {
        HttpResponse<String> r = get("/");

        assertThat(r.statusCode()).isEqualTo(302);
        assertThat(location(r)).endsWith("/home");
    }

    @Test
    void newUserGetsCookieAndEmptyState() throws Exception {
        HttpResponse<String> home = get("/home");

        assertThat(home.statusCode()).isEqualTo(200);
        assertThat(home.headers().allValues("Set-Cookie"))
                .anyMatch(c -> c.startsWith("UUID_COOKIE="));
        assertThat(home.body()).contains("Ссылок пока нет");
        assertThat(home.body()).doesNotContain("class=\"notice\"");
    }

    @Test
    void addLinkShowsShortLink() throws Exception {
        get("/home");

        HttpResponse<String> add = post("/add-link",
                "url=" + enc("https://example.com/catalog/shoes?color=black&size=42"));
        assertThat(add.statusCode()).as(add.body()).isEqualTo(302);
        assertThat(location(add)).endsWith("/home");

        String page = get("/home").body();
        assertThat(page).contains("Ваши ссылки");
        assertThat(page).doesNotContain("Ссылок пока нет");
        assertThat(page).containsPattern(SHORT_LINK);
    }

    @Test
    void deleteLinkShowsNotice() throws Exception {
        get("/home");
        post("/add-link", "url=" + enc("https://example.com/to-delete"));

        String page = get("/home").body();
        Matcher m = DELETE_FORM.matcher(page);
        assertThat(m.find()).as("форма удаления на странице").isTrue();
        String shortUrl = m.group(1);

        HttpResponse<String> del = post("/delete-link", "link=" + enc(shortUrl));
        assertThat(del.statusCode()).as(del.body()).isEqualTo(302);
        assertThat(location(del)).endsWith("/home");

        String after = get("/home").body();
        assertThat(after).contains("class=\"notice\"");
        assertThat(after).contains("Ссылка удалена");
        assertThat(after).contains(shortUrl);                 // в списке удалённых
        assertThat(after).doesNotContain("class=\"link-short\"");
        assertThat(after).contains("Ссылок пока нет");
    }

    @Test
    void updateLinkChangesLimitAndTtl() throws Exception {
        get("/home");
        post("/add-link", "url=" + enc("https://example.com/update-me"));

        Matcher m = SHORT_LINK.matcher(get("/home").body());
        assertThat(m.find()).isTrue();
        String shortUrl = m.group(2);

        HttpResponse<String> upd = post("/update-link",
                "link=" + enc(shortUrl) + "&ttl-1=none&limit=5");
        assertThat(upd.statusCode()).as(upd.body()).isEqualTo(302);
        assertThat(location(upd)).endsWith("/home");

        String page = get("/home").body();
        assertThat(page).contains("Лимит: 0 из 5");
        assertThat(page).contains("Без срока");
    }

    @Test
    void followingShortLinkIncrementsCounter() throws Exception {
        get("/home");
        post("/add-link", "url=" + enc("https://example.com/a"));

        Matcher m = SHORT_LINK.matcher(get("/home").body());
        assertThat(m.find()).isTrue();
        String suffix = m.group(1);
        String path = suffix.startsWith("/") ? suffix : "/" + suffix;

        HttpResponse<String> follow = get(path);
        assertThat(follow.statusCode()).isEqualTo(302);

        assertThat(get("/home").body()).contains("1 переходов");
    }

    @Test
    void usersDoNotSeeEachOthersLinks() throws Exception {
        get("/home");
        post("/add-link", "url=" + enc("https://example.com/private"));
        assertThat(get("/home").body()).containsPattern(SHORT_LINK);

        newClient();   // другой пользователь, cookie сброшен
        String other = get("/home").body();
        assertThat(other).doesNotContainPattern(SHORT_LINK);
        assertThat(other).contains("Ссылок пока нет");
    }

    private HttpResponse<String> get(String path) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(baseUrl + path)).GET();
        if (cookie != null) {
            b.header("Cookie", cookie);
        }
        return remember(client.send(b.build(),
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8)));
    }

    private HttpResponse<String> post(String path, String form) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(baseUrl + path))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(form));
        if (cookie != null) {
            b.header("Cookie", cookie);
        }
        return remember(client.send(b.build(),
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8)));
    }

    private HttpResponse<String> remember(HttpResponse<String> r) {
        r.headers().allValues("Set-Cookie").stream()
                .filter(c -> c.startsWith("UUID_COOKIE="))
                .findFirst()
                .ifPresent(c -> cookie = c.split(";", 2)[0]);
        return r;
    }

    private static String location(HttpResponse<?> r) {
        return r.headers().firstValue("Location").orElse("");
    }

    private static String enc(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8);
    }
}