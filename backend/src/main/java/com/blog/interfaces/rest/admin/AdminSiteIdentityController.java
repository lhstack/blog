package com.blog.interfaces.rest.admin;

import com.blog.application.setting.SiteIdentityApplicationService;
import com.blog.application.setting.SiteIdentityApplicationService.IdentityView;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/settings/site/identity")
public class AdminSiteIdentityController {
    private final SiteIdentityApplicationService service;

    public AdminSiteIdentityController(SiteIdentityApplicationService service) {
        this.service = service;
    }

    @GetMapping
    public IdentityView current() {
        return service.current();
    }

    @PutMapping
    public IdentityView update(@Valid @RequestBody IdentityRequest request) {
        return service.update(request.name(), request.title(), request.description(), request.github(), request.email());
    }

    public record IdentityRequest(String name, String title, String description, String github,
                                  @Email(message = "请输入有效的联系邮箱")
                                  @Size(max = 254, message = "联系邮箱最多 254 字") String email) {
        public IdentityRequest {
            if (email != null) email = email.strip();
        }
    }
}
