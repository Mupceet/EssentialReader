package io.legado.app.eink.bridge

import io.legado.app.eink.contract.ReaderTipVisual as ContractReaderTipVisual
import io.legado.app.feature.reader.core.model.ReaderTipVisual as HostReaderTipVisual
import org.junit.Assert.assertEquals
import org.junit.Test

/** 宿主视觉跨桥：经典电池在墨水屏统一替换为框内电量，其余直通。 */
class ReaderTipVisualContractTest {

    @Test
    fun `经典电池替换为框内电量`() {
        assertEquals(
            ContractReaderTipVisual.BATTERY_INNER,
            tipVisualToContract(HostReaderTipVisual.BATTERY_CLASSIC),
        )
    }

    @Test
    fun `其余视觉类型原样直通`() {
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
