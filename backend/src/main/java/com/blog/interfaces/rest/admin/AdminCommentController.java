package com.blog.interfaces.rest.admin;

import com.blog.application.comment.CommentApplicationService;
import com.blog.application.comment.CommentKeywordRules;
import com.blog.application.comment.CommentViews.CommentView;
import com.blog.domain.common.DateRange;
import com.blog.domain.common.PageResult;
import com.blog.interfaces.rest.support.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import jakarta.validation.Valid;

import org.springframework.web.bind.annotation.PutMapping;

import java.time.LocalDate;
import java.util.List;

@Tag(name = "后台-评论", description = "评论审核与删除")
@RestController
@RequestMapping("/api/admin/comments")
public class AdminCommentController {

    private final CommentApplicationService commentService;
    private final CommentKeywordRules keywordRules;

    public AdminCommentController(CommentApplicationService commentService, CommentKeywordRules keywordRules) {
        this.commentService = commentService;
        this.keywordRules = keywordRules;
    }

    @Operation(summary = "评论列表")
    @GetMapping
    public PageResult<CommentView> list(
            @RequestParam(required = false, defaultValue = "ALL") String status,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(required = false) Long articleId,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to) {
        return commentService.search(status, articleId, keyword, new DateRange(from, to), page, size);
    }

    @Operation(summary = "审核评论", description = "action: approve / reject")
    @PostMapping("/{id}/moderate")
    public CommentView moderate(@PathVariable Long id, @RequestParam String action) {
        return commentService.moderate(id, action);
    }

    @PostMapping("/keyword-rules/enable")
    public boolean enableKeywordRules() { return keywordRules.setEnabled(true); }

    @PostMapping("/keyword-rules/disable")
    public boolean disableKeywordRules() { return keywordRules.setEnabled(false); }

    @GetMapping("/keyword-rules/enabled")
    public boolean keywordRulesEnabled() { return keywordRules.enabled(); }

    @PutMapping("/keyword-rules/enabled")
    public boolean setKeywordRulesEnabled(@Valid @RequestBody KeywordRulesEnabledRequest request) {
        return keywordRules.setEnabled(request.enabled());
    }

    @GetMapping("/keyword-rules")
    public List<String> keywordRules() { return keywordRules.get(); }

    @PutMapping("/keyword-rules")
    public List<String> saveKeywordRules(@Valid @RequestBody KeywordRulesRequest request) {
        keywordRules.set(request.keywords());
        return keywordRules.get();
    }

    @Operation(summary = "批量审核评论")
    @PostMapping("/moderate")
    public ApiResponse<Integer> moderateBatch(@Valid @RequestBody BatchModeration request) {
        return ApiResponse.ok(commentService.moderateAll(request.ids(), request.action()));
    }

    @Operation(summary = "删除评论")
    @DeleteMapping("/{id}")
    public ApiResponse<Void> delete(@PathVariable Long id) {
        commentService.delete(id);
        return ApiResponse.ok();
    }
}

record KeywordRulesEnabledRequest(@jakarta.validation.constraints.NotNull Boolean enabled) {}

record KeywordRulesRequest(@jakarta.validation.constraints.Size(max = 100) List<@jakarta.validation.constraints.Size(max = 100) String> keywords) {}

record BatchModeration(@jakarta.validation.constraints.NotEmpty @jakarta.validation.constraints.Size(max = 100) List<Long> ids,
                       @jakarta.validation.constraints.NotBlank String action) {}
