package com.zhi.system.service.impl;

import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import com.zhi.system.domain.EmailLog;
import com.zhi.system.mapper.EmailLogMapper;
import com.zhi.system.service.MailConfigService;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 邮件重试的抢占语义：多实例/重叠调度下必须先把日志原子认领为“发送中”才能发信。
 */
@ExtendWith(MockitoExtension.class)
class EmailRetryClaimTest
{
    @Mock
    private EmailLogMapper emailLogMapper;

    @Mock
    private MailConfigService mailConfigService;

    @Mock
    private JavaMailSender mailSender;

    @InjectMocks
    private EmailServiceImpl emailService;

    private EmailLog entry;

    @BeforeEach
    void setUp()
    {
        entry = new EmailLog();
        entry.setId(7L);
        entry.setRecipient("user@example.com");
        entry.setSubject("通知");
        entry.setContent("正文");
        entry.setRetryCount(0);
    }

    @Test
    void claimSuccessSendsOnceAndWritesBackResult()
    {
        when(mailConfigService.isReady()).thenReturn(true);
        when(mailConfigService.getFrom()).thenReturn("from@example.com");
        when(mailConfigService.getSender()).thenReturn(mailSender);
        when(emailLogMapper.selectRetryableNotifyLogs(3, 50)).thenReturn(List.of(entry));
        when(emailLogMapper.claimRetry(7L, 3)).thenReturn(1);

        assertEquals(1, emailService.retryFailedNotifyMails());

        verify(emailLogMapper).claimRetry(7L, 3);
        verify(mailSender).send(any(SimpleMailMessage.class));
        verify(emailLogMapper).finishRetry(7L, EmailLog.STATUS_SUCCESS, null);
    }

    @Test
    void claimLostMeansAnotherInstanceOwnsTheMailSoThisOneDoesNotSend()
    {
        when(mailConfigService.isReady()).thenReturn(true);
        when(emailLogMapper.selectRetryableNotifyLogs(3, 50)).thenReturn(List.of(entry));
        when(emailLogMapper.claimRetry(7L, 3)).thenReturn(0);

        assertEquals(0, emailService.retryFailedNotifyMails());

        verify(mailSender, never()).send(any(SimpleMailMessage.class));
        verify(emailLogMapper, never()).finishRetry(any(), any(), any());
    }

    @Test
    void unreadyMailSkipsDatabaseScan()
    {
        when(mailConfigService.isReady()).thenReturn(false);

        assertEquals(0, emailService.retryFailedNotifyMails());

        verify(emailLogMapper, never()).selectRetryableNotifyLogs(anyInt(), anyInt());
    }
}
