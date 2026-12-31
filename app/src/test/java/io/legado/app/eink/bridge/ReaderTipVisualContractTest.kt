package io.legado.app.eink.bridge

import io.legado.app.eink.contract.ReaderTipVisual as ContractReaderTipVisual
import io.legado.app.feature.reader.core.model.ReaderTipVisual as HostReaderTipVisual
import org.junit.Assert.assertEquals
import org.junit.Test

/** 宿主视觉跨桥：两端视觉枚举同构，逐项直通。 */
class ReaderTipVisualContractTest {

    @Test
    fun `视觉类型原样直通`() {
        assertEquals(
            ContractReaderTipVisual.TEXT,
            tipVisualToContract(HostReaderTipVisual.TEXT),
        )
        assertEquals(
            ContractReaderTipVisual.BATTERY_OUTER,
            tipVisualToContract(HostReaderTipVisual.BATTERY_OUTER),
        )
        assertEquals(
            ContractReaderTipVisual.BATTERY_INNER,
            tipVisualToContract(HostReaderTipVisual.BATTERY_INNER),
        )
        assertEquals(
            ContractReaderTipVisual.BATTERY_ICON,
            tipVisualToContract(HostReaderTipVisual.BATTERY_ICON),
        )
        assertEquals(
            ContractReaderTipVisual.ARROW,
            tipVisualToContract(HostReaderTipVisual.ARROW),
        )
    }
}
