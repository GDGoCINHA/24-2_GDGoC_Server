package inha.gdgoc.domain.resource;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import inha.gdgoc.domain.resource.service.S3Service;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** 업로드는 로그인한 사용자만 한다. 익명 업로드를 열면 누구나 우리 버킷에 파일을 올려 배포할 수 있다. */
@ActiveProfiles("test")
@SpringBootTest
@AutoConfigureMockMvc
class FileUploadSecurityTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private S3Service s3Service;

    @Test
    void fileUpload_requiresLogin() throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "a.png", "image/png", new byte[]{1});

        mockMvc.perform(multipart("/api/v1/fileupload").file(file))
                .andExpect(status().isUnauthorized());

        verify(s3Service, never()).upload(any(), any(), any());
    }
}
