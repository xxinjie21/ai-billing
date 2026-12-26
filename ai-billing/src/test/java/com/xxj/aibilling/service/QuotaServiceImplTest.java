package com.xxj.aibilling.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.xxj.aibilling.common.domain.Result;
import com.xxj.aibilling.domain.dto.QuotaCommitRequest;
import com.xxj.aibilling.domain.dto.QuotaReleaseRequest;
import com.xxj.aibilling.domain.dto.QuotaReserveRequest;
import com.xxj.aibilling.domain.po.AiQuota;
import com.xxj.aibilling.domain.po.AiQuotaLedger;
import com.xxj.aibilling.mapper.AiQuotaLedgerMapper;
import com.xxj.aibilling.mapper.AiQuotaMapper;
import com.xxj.aibilling.service.impl.QuotaServiceImpl;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DuplicateKeyException;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 额度三段式服务的纯单测：补齐幂等、额度不足、条件更新影响 0 行、流水写入失败等分支。
 */
@ExtendWith(MockitoExtension.class)
class QuotaServiceImplTest {

    @Mock
    private AiQuotaMapper aiQuotaMapper;
    @Mock
    private AiQuotaLedgerMapper aiQuotaLedgerMapper;
    @InjectMocks
    private QuotaServiceImpl quotaService;

    @BeforeAll
    static void initTableInfo() {
        // LambdaQueryWrapper 需要实体元数据缓存，纯单测不启动 MyBatis，这里手动初始化
        if (TableInfoHelper.getTableInfo(AiQuota.class) == null) {
            TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), "quota-test"), AiQuota.class);
        }
        if (TableInfoHelper.getTableInfo(AiQuotaLedger.class) == null) {
            TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), "ledger-test"), AiQuotaLedger.class);
        }
    }

    private QuotaReserveRequest reserveRequest(String requestId, String amount) {
        QuotaReserveRequest req = new QuotaReserveRequest();
        req.setRequestId(requestId);
        req.setScopeType("dept");
        req.setScopeId("dept-1");
        req.setPeriod("2026-12");
        req.setAmount(new BigDecimal(amount));
        return req;
    }

    private QuotaCommitRequest commitRequest(String requestId) {
        QuotaCommitRequest req = new QuotaCommitRequest();
        req.setRequestId(requestId);
        return req;
    }

    private QuotaReleaseRequest releaseRequest(String requestId) {
        QuotaReleaseRequest req = new QuotaReleaseRequest();
        req.setRequestId(requestId);
        req.setScopeType("dept");
        req.setScopeId("dept-1");
        req.setPeriod("2026-12");
        return req;
    }

    private AiQuota quota(long id) {
        AiQuota quota = new AiQuota();
        quota.setId(id);
        quota.setScopeType("dept");
        quota.setScopeId("dept-1");
        quota.setPeriod("2026-12");
        quota.setTotal(new BigDecimal("100.000000"));
        quota.setUsed(new BigDecimal("10.000000"));
        quota.setVersion(3);
        return quota;
    }

    private AiQuotaLedger ledger(String requestId, String type, String amount) {
        AiQuotaLedger ledger = new AiQuotaLedger();
        ledger.setRequestId(requestId);
        ledger.setChangeType(type);
        ledger.setAmount(new BigDecimal(amount));
        return ledger;
    }

    // ---------- reserve ----------

    @Test
    void reserveWithExistingReserveLedgerReturnsOkWithoutTouchingQuota() {
        when(aiQuotaLedgerMapper.selectCount(any())).thenReturn(1L);

        Result result = quotaService.reserve(reserveRequest("req-1", "5"));

        assertThat(result.getSuccess()).isTrue();
        verifyNoInteractions(aiQuotaMapper);
        verify(aiQuotaLedgerMapper, never()).insert(any(AiQuotaLedger.class));
    }

    @Test
    void reserveFailsWhenQuotaRowMissing() {
        when(aiQuotaLedgerMapper.selectCount(any())).thenReturn(0L);
        when(aiQuotaMapper.selectOne(any())).thenReturn(null);

        Result result = quotaService.reserve(reserveRequest("req-2", "5"));

        assertThat(result.getSuccess()).isFalse();
        assertThat(result.getErrorMsg())
                .contains("额度未初始化")
                .contains("dept")
                .contains("dept-1")
                .contains("2026-12");
        verify(aiQuotaMapper, never()).reserveQuota(any(), any());
        verify(aiQuotaLedgerMapper, never()).insert(any(AiQuotaLedger.class));
    }

    @Test
    void reserveFailsWhenConditionalUpdateAffectsZeroRows() {
        when(aiQuotaLedgerMapper.selectCount(any())).thenReturn(0L);
        when(aiQuotaMapper.selectOne(any())).thenReturn(quota(7L));
        when(aiQuotaMapper.reserveQuota(7L, new BigDecimal("5"))).thenReturn(0);

        Result result = quotaService.reserve(reserveRequest("req-3", "5"));

        assertThat(result.getSuccess()).isFalse();
        assertThat(result.getErrorMsg()).isEqualTo("额度不足");
        verify(aiQuotaLedgerMapper, never()).insert(any(AiQuotaLedger.class));
    }

    @Test
    void reserveSuccessWritesReserveLedgerWithRequestedAmount() {
        when(aiQuotaLedgerMapper.selectCount(any())).thenReturn(0L);
        when(aiQuotaMapper.selectOne(any())).thenReturn(quota(7L));
        when(aiQuotaMapper.reserveQuota(7L, new BigDecimal("5.25"))).thenReturn(1);

        Result result = quotaService.reserve(reserveRequest("req-4", "5.25"));

        assertThat(result.getSuccess()).isTrue();
        ArgumentCaptor<AiQuotaLedger> captor = ArgumentCaptor.forClass(AiQuotaLedger.class);
        verify(aiQuotaLedgerMapper).insert(captor.capture());
        AiQuotaLedger saved = captor.getValue();
        assertThat(saved.getRequestId()).isEqualTo("req-4");
        assertThat(saved.getChangeType()).isEqualTo("reserve");
        assertThat(saved.getAmount()).isEqualByComparingTo("5.25");
        assertThat(saved.getCreatedAt()).isNotNull();
    }

    @Test
    void reserveLedgerDuplicateKeyPropagatesForTransactionRollback() {
        when(aiQuotaLedgerMapper.selectCount(any())).thenReturn(0L);
        when(aiQuotaMapper.selectOne(any())).thenReturn(quota(7L));
        when(aiQuotaMapper.reserveQuota(7L, new BigDecimal("5"))).thenReturn(1);
        when(aiQuotaLedgerMapper.insert(any(AiQuotaLedger.class)))
                .thenThrow(new DuplicateKeyException("uk_ledger_request_type"));

        assertThatThrownBy(() -> quotaService.reserve(reserveRequest("req-5", "5")))
                .isInstanceOf(DuplicateKeyException.class);
    }

    // ---------- commit ----------

    @Test
    void commitWithoutReserveLedgerFails() {
        when(aiQuotaLedgerMapper.selectCount(any())).thenReturn(0L);

        Result result = quotaService.commit(commitRequest("req-c1"));

        assertThat(result.getSuccess()).isFalse();
        assertThat(result.getErrorMsg()).contains("没有对应的 reserve 记录").contains("req-c1");
        verifyNoInteractions(aiQuotaMapper);
        verify(aiQuotaLedgerMapper, never()).insert(any(AiQuotaLedger.class));
    }

    @Test
    void commitTwiceIsIdempotentAndDoesNotWriteSecondLedger() {
        // 第一次查 reserve 存在，第二次查 commit 已存在
        when(aiQuotaLedgerMapper.selectCount(any())).thenReturn(1L, 1L);

        Result result = quotaService.commit(commitRequest("req-c2"));

        assertThat(result.getSuccess()).isTrue();
        verify(aiQuotaLedgerMapper, never()).selectList(any());
        verify(aiQuotaLedgerMapper, never()).insert(any(AiQuotaLedger.class));
        verifyNoInteractions(aiQuotaMapper);
    }

    @Test
    void commitSuccessWritesCommitLedgerWithReservedAmount() {
        when(aiQuotaLedgerMapper.selectCount(any())).thenReturn(1L, 0L);
        when(aiQuotaLedgerMapper.selectList(any()))
                .thenReturn(List.of(ledger("req-c3", "reserve", "2.500000")));

        Result result = quotaService.commit(commitRequest("req-c3"));

        assertThat(result.getSuccess()).isTrue();
        ArgumentCaptor<AiQuotaLedger> captor = ArgumentCaptor.forClass(AiQuotaLedger.class);
        verify(aiQuotaLedgerMapper).insert(captor.capture());
        AiQuotaLedger saved = captor.getValue();
        assertThat(saved.getRequestId()).isEqualTo("req-c3");
        assertThat(saved.getChangeType()).isEqualTo("commit");
        assertThat(saved.getAmount()).isEqualByComparingTo("2.500000");
        assertThat(saved.getCreatedAt()).isNotNull();
        verifyNoInteractions(aiQuotaMapper);
    }

    @Test
    void commitDoesNotModifyQuotaUsed() {
        when(aiQuotaLedgerMapper.selectCount(any())).thenReturn(1L, 0L);
        when(aiQuotaLedgerMapper.selectList(any()))
                .thenReturn(List.of(ledger("req-c4", "reserve", "1")));

        quotaService.commit(commitRequest("req-c4"));

        verify(aiQuotaMapper, never()).reserveQuota(any(), any());
        verify(aiQuotaMapper, never()).releaseQuota(any(), any());
        verify(aiQuotaMapper, never()).updateById(any(AiQuota.class));
    }

    @Test
    void commitWhenReserveLedgerListEmptyWritesZeroAmount() {
        when(aiQuotaLedgerMapper.selectCount(any())).thenReturn(1L, 0L);
        when(aiQuotaLedgerMapper.selectList(any())).thenReturn(List.of());

        Result result = quotaService.commit(commitRequest("req-c5"));

        assertThat(result.getSuccess()).isTrue();
        ArgumentCaptor<AiQuotaLedger> captor = ArgumentCaptor.forClass(AiQuotaLedger.class);
        verify(aiQuotaLedgerMapper).insert(captor.capture());
        assertThat(captor.getValue().getAmount()).isEqualByComparingTo("0");
    }

    @Test
    void commitLedgerDuplicateKeyPropagates() {
        when(aiQuotaLedgerMapper.selectCount(any())).thenReturn(1L, 0L);
        when(aiQuotaLedgerMapper.selectList(any()))
                .thenReturn(List.of(ledger("req-c6", "reserve", "1")));
        when(aiQuotaLedgerMapper.insert(any(AiQuotaLedger.class)))
                .thenThrow(new DuplicateKeyException("uk_ledger_request_type"));

        assertThatThrownBy(() -> quotaService.commit(commitRequest("req-c6")))
                .isInstanceOf(DuplicateKeyException.class);
    }

    // ---------- release ----------

    @Test
    void releaseWithoutReserveLedgerFails() {
        when(aiQuotaLedgerMapper.selectCount(any())).thenReturn(0L);

        Result result = quotaService.release(releaseRequest("req-r1"));

        assertThat(result.getSuccess()).isFalse();
        assertThat(result.getErrorMsg()).contains("没有对应的 reserve 记录").contains("req-r1");
        verifyNoInteractions(aiQuotaMapper);
        verify(aiQuotaLedgerMapper, never()).insert(any(AiQuotaLedger.class));
    }

    @Test
    void releaseTwiceIsIdempotentAndDoesNotDecreaseAgain() {
        when(aiQuotaLedgerMapper.selectCount(any())).thenReturn(1L, 1L);

        Result result = quotaService.release(releaseRequest("req-r2"));

        assertThat(result.getSuccess()).isTrue();
        verifyNoInteractions(aiQuotaMapper);
        verify(aiQuotaLedgerMapper, never()).insert(any(AiQuotaLedger.class));
    }

    @Test
    void releaseFailsWhenQuotaRowMissing() {
        when(aiQuotaLedgerMapper.selectCount(any())).thenReturn(1L, 0L);
        when(aiQuotaMapper.selectOne(any())).thenReturn(null);

        Result result = quotaService.release(releaseRequest("req-r3"));

        assertThat(result.getSuccess()).isFalse();
        assertThat(result.getErrorMsg()).isEqualTo("额度行不存在，无法 release");
        verify(aiQuotaMapper, never()).releaseQuota(any(), any());
        verify(aiQuotaLedgerMapper, never()).insert(any(AiQuotaLedger.class));
    }

    @Test
    void releaseFailsWhenConditionalUpdateAffectsZeroRows() {
        when(aiQuotaLedgerMapper.selectCount(any())).thenReturn(1L, 0L);
        when(aiQuotaMapper.selectOne(any())).thenReturn(quota(9L));
        when(aiQuotaLedgerMapper.selectList(any()))
                .thenReturn(List.of(ledger("req-r4", "reserve", "0.75")));
        when(aiQuotaMapper.releaseQuota(9L, new BigDecimal("0.75"))).thenReturn(0);

        Result result = quotaService.release(releaseRequest("req-r4"));

        assertThat(result.getSuccess()).isFalse();
        assertThat(result.getErrorMsg()).isEqualTo("释放失败，used 不足以覆盖本次 release");
        verify(aiQuotaLedgerMapper, never()).insert(any(AiQuotaLedger.class));
    }

    @Test
    void releaseSuccessRestoresReservedAmountAndWritesReleaseLedger() {
        when(aiQuotaLedgerMapper.selectCount(any())).thenReturn(1L, 0L);
        when(aiQuotaMapper.selectOne(any())).thenReturn(quota(9L));
        when(aiQuotaLedgerMapper.selectList(any()))
                .thenReturn(List.of(ledger("req-r5", "reserve", "3.125000")));
        when(aiQuotaMapper.releaseQuota(9L, new BigDecimal("3.125000"))).thenReturn(1);

        Result result = quotaService.release(releaseRequest("req-r5"));

        assertThat(result.getSuccess()).isTrue();
        ArgumentCaptor<AiQuotaLedger> captor = ArgumentCaptor.forClass(AiQuotaLedger.class);
        verify(aiQuotaLedgerMapper).insert(captor.capture());
        AiQuotaLedger saved = captor.getValue();
        assertThat(saved.getRequestId()).isEqualTo("req-r5");
        assertThat(saved.getChangeType()).isEqualTo("release");
        assertThat(saved.getAmount()).isEqualByComparingTo("3.125000");
        assertThat(saved.getCreatedAt()).isNotNull();
    }

    @Test
    void releaseLedgerDuplicateKeyPropagates() {
        when(aiQuotaLedgerMapper.selectCount(any())).thenReturn(1L, 0L);
        when(aiQuotaMapper.selectOne(any())).thenReturn(quota(9L));
        when(aiQuotaLedgerMapper.selectList(any()))
                .thenReturn(List.of(ledger("req-r6", "reserve", "1")));
        when(aiQuotaMapper.releaseQuota(9L, new BigDecimal("1"))).thenReturn(1);
        when(aiQuotaLedgerMapper.insert(any(AiQuotaLedger.class)))
                .thenThrow(new DuplicateKeyException("uk_ledger_request_type"));

        assertThatThrownBy(() -> quotaService.release(releaseRequest("req-r6")))
                .isInstanceOf(DuplicateKeyException.class);
    }

    // ---------- list ----------

    @Test
    void listReturnsMapperRowsAndAppliesOptionalFilters() {
        List<AiQuota> rows = List.of(quota(2L), quota(1L));
        when(aiQuotaMapper.selectList(any())).thenReturn(rows);

        Result result = quotaService.list("dept", "2026-12");

        assertThat(result.getSuccess()).isTrue();
        assertThat(result.getData()).isSameAs(rows);
        ArgumentCaptor<Wrapper<AiQuota>> captor = ArgumentCaptor.forClass(Wrapper.class);
        verify(aiQuotaMapper).selectList(captor.capture());
        String sql = captor.getValue().getSqlSegment();
        assertThat(sql).contains("scope_type").contains("period").contains("ORDER BY id DESC");
    }

    @Test
    void listWithBlankFiltersSkipsConditions() {
        List<AiQuota> rows = List.of(quota(1L));
        when(aiQuotaMapper.selectList(any())).thenReturn(rows);

        Result result = quotaService.list("  ", null);

        assertThat(result.getSuccess()).isTrue();
        assertThat(result.getData()).isSameAs(rows);
        ArgumentCaptor<Wrapper<AiQuota>> captor = ArgumentCaptor.forClass(Wrapper.class);
        verify(aiQuotaMapper).selectList(captor.capture());
        String sql = captor.getValue().getSqlSegment();
        assertThat(sql).doesNotContain("scope_type").doesNotContain("period");
        assertThat(sql).contains("ORDER BY id DESC");
    }

    @Test
    void listMapperExceptionPropagates() {
        when(aiQuotaMapper.selectList(any())).thenThrow(new RuntimeException("查询失败"));

        assertThatThrownBy(() -> quotaService.list(null, null))
                .isInstanceOf(RuntimeException.class)
                .hasMessage("查询失败");
    }

}
