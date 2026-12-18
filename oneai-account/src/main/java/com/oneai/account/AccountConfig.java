package com.oneai.account;

import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * 账号模块装配。
 */
@Configuration
public class AccountConfig {

    private static final Logger log = LoggerFactory.getLogger(AccountConfig.class);

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    /**
     * 生产环境必须提供真正的邮件实现。
     *
     * <p>没有它时，密码重置与邮箱验证令牌会被写进日志，令牌在有效期内等于凭据泄漏。
     * 这里在启动阶段就明确报错，而不是让「找回密码」功能悄悄退化。
     */
    @Bean
    public MailSenderGuard mailSenderGuard(ObjectProvider<MailSender> mailSenderProvider,
                                           Environment environment) {
        boolean devProfile = List.of("dev", "local", "test")
                .contains(environment.getProperty("spring.profiles.active", "default"));
        if (!devProfile && mailSenderProvider.getIfAvailable() == null) {
            throw new IllegalStateException(
                    "生产环境缺少 MailSender 实现：请提供 SMTP/第三方邮件服务的实现，"
                            + "否则密码重置与邮箱验证令牌会被记录到日志");
        }
        log.debug("邮件发送实现已就绪");
        return new MailSenderGuard();
    }

    /** 标记 bean：用于在启动阶段校验邮件能力是否可用。 */
    public static class MailSenderGuard {
    }
}
