import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import ru.shortLinkService.controller.CommonController;
import ru.shortLinkService.entity.dto.LinkDto;
import ru.shortLinkService.service.LinkService;

import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

@ExtendWith(MockitoExtension.class)
class CommonControllerTest {

    @Mock LinkService service;
    @InjectMocks CommonController controller;

    MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.standaloneSetup(controller).build();
    }

        @Test
        void rootRedirectsToHome() throws Exception {
            mvc.perform(get("/"))
                    .andExpect(status().is3xxRedirection())
                    .andExpect(redirectedUrl("/home"));
        }

        @Test
        void homeShowsMainPageWithModel() throws Exception {
            when(service.generateUUID(any(), any())).thenReturn(UUID.randomUUID());
            when(service.findAllLinksUser(any())).thenReturn(mock(LinkDto.class));

            mvc.perform(get("/home"))
                    .andExpect(status().isOk())
                    .andExpect(view().name("main-page"))
                    .andExpect(model().attributeExists("links", "linksDeleted",
                            "numberLinksUser", "numberLinksDeleted"));
        }

        @Test
        void addLinkSavesAndRedirects() throws Exception {
            UUID id = UUID.randomUUID();
            when(service.getUUID(any())).thenReturn(id);

            mvc.perform(post("/add-link")
                            .cookie(new Cookie("UUID_COOKIE", id.toString()))
                            .param("url", "https://example.com"))
                    .andExpect(redirectedUrl("/home"));

            verify(service).saveLink(id.toString(), "https://example.com");
        }

        @Test
        void deleteLinkCallsServiceAndRedirects() throws Exception {
            mvc.perform(post("/delete-link")
                            .cookie(new Cookie("UUID_COOKIE", "abc"))
                            .param("link", "aB3dE9"))
                    .andExpect(redirectedUrl("/home"));

            verify(service).deleteLink(eq("abc"), eq("aB3dE9"));
        }
    }

