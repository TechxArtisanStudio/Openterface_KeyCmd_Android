package com.openterface.keymod;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class AlternatePopupGeometryTest {

    private static boolean[] allOn() {
        boolean[] o = new boolean[AlternatePopupGeometry.SLOT_COUNT];
        java.util.Arrays.fill(o, true);
        return o;
    }

    private static int pick(float dx, float dy, boolean[] occupied) {
        return AlternatePopupGeometry.pickSlot(dx, dy, 10f, 200f, 20f, occupied);
    }

    @Test
    public void insideMinRadius_returnsDefault() {
        int r = pick(3f, 2f, allOn());
        assertEquals(AlternatePopupGeometry.RESULT_DEFAULT, r);
    }

    @Test
    public void beyondCancel_returnsCancel() {
        int r = AlternatePopupGeometry.pickSlot(500f, 0f, 10f, 200f, 20f, allOn());
        assertEquals(AlternatePopupGeometry.RESULT_CANCEL, r);
    }

    @Test
    public void neutralCross_returnsDefault() {
        float s = 16f;
        int r = pick(s, s, allOn());
        assertEquals(AlternatePopupGeometry.RESULT_DEFAULT, r);
    }

    @Test
    public void straightUp_selectsSlotUp() {
        int r = pick(0f, -80f, allOn());
        assertEquals(AlternatePopupGeometry.SLOT_UP, r);
    }

    /** KM Basic hold-lock popup only enables the up cell (same geometry as full alternates). */
    @Test
    public void straightUp_selectsSlotUp_whenOnlyUpOccupied() {
        boolean[] o = new boolean[AlternatePopupGeometry.SLOT_COUNT];
        o[AlternatePopupGeometry.SLOT_UP] = true;
        int r = pick(0f, -80f, o);
        assertEquals(AlternatePopupGeometry.SLOT_UP, r);
    }

    @Test
    public void straightDown_selectsSlotDown() {
        int r = pick(0f, 80f, allOn());
        assertEquals(AlternatePopupGeometry.SLOT_DOWN, r);
    }

    @Test
    public void straightLeft_selectsSlotLeft() {
        int r = pick(-80f, 0f, allOn());
        assertEquals(AlternatePopupGeometry.SLOT_LEFT, r);
    }

    @Test
    public void straightRight_selectsSlotRight() {
        int r = pick(80f, 0f, allOn());
        assertEquals(AlternatePopupGeometry.SLOT_RIGHT, r);
    }

    @Test
    public void upLeft_selectsUpLeft() {
        int r = pick(-80f, -80f, allOn());
        assertEquals(AlternatePopupGeometry.SLOT_UP_LEFT, r);
    }

    @Test
    public void upRight_selectsUpRight() {
        int r = pick(80f, -80f, allOn());
        assertEquals(AlternatePopupGeometry.SLOT_UP_RIGHT, r);
    }

    @Test
    public void downLeft_selectsDownLeft() {
        int r = pick(-80f, 80f, allOn());
        assertEquals(AlternatePopupGeometry.SLOT_DOWN_LEFT, r);
    }

    @Test
    public void downRight_selectsDownRight() {
        int r = pick(80f, 80f, allOn());
        assertEquals(AlternatePopupGeometry.SLOT_DOWN_RIGHT, r);
    }

    @Test
    public void emptySlot_returnsCancel() {
        boolean[] o = allOn();
        o[AlternatePopupGeometry.SLOT_UP_RIGHT] = false;
        int r = AlternatePopupGeometry.pickSlot(80f, -80f, 10f, 200f, 20f, o);
        assertEquals(AlternatePopupGeometry.RESULT_CANCEL, r);
    }

    @Test
    public void diagonalMarkedOccupied_doesNotCancel() {
        boolean[] o = new boolean[AlternatePopupGeometry.SLOT_COUNT];
        // Runtime gesture fallback can mark empty diagonals occupied when vertical cardinal exists.
        o[AlternatePopupGeometry.SLOT_UP] = true;
        o[AlternatePopupGeometry.SLOT_UP_RIGHT] = true;
        int r = AlternatePopupGeometry.pickSlot(80f, -80f, 10f, 200f, 20f, o);
        assertEquals(AlternatePopupGeometry.SLOT_UP_RIGHT, r);
    }

    @Test
    public void diagonalNotOccupied_stillCancels() {
        boolean[] o = new boolean[AlternatePopupGeometry.SLOT_COUNT];
        o[AlternatePopupGeometry.SLOT_UP] = true;
        o[AlternatePopupGeometry.SLOT_UP_RIGHT] = false;
        int r = AlternatePopupGeometry.pickSlot(80f, -80f, 10f, 200f, 20f, o);
        assertEquals(AlternatePopupGeometry.RESULT_CANCEL, r);
    }

    private static int row(float x, float... centres) {
        float[] ys = new float[centres.length];
        java.util.Arrays.fill(ys, 1f);
        return AlternatePopupGeometry.gridIndexAt(x, 0f, centres, ys, centres.length);
    }

    @Test
    public void rowPicksCellUnderFinger() {
        float[] centres = {100f, 144f, 188f, 232f};
        assertEquals(0, row(96f, centres));
        assertEquals(1, row(150f, centres));
        assertEquals(3, row(240f, centres));
    }

    @Test
    public void rowOutsideEndsClampsToNearestCell() {
        float[] centres = {100f, 144f, 188f};
        assertEquals(0, row(4f, centres));
        assertEquals(2, row(400f, centres));
    }

    @Test
    public void rowWithoutCells_cancels() {
        assertEquals(AlternatePopupGeometry.RESULT_CANCEL,
                AlternatePopupGeometry.gridIndexAt(0f, 0f, new float[0], new float[0], 0));
    }

    private static int grid(float x, float y, float[] xs, float[] ys) {
        return AlternatePopupGeometry.gridIndexAt(x, y, xs, ys, xs.length);
    }

    @Test
    public void wrappedGridPicksTheRowUnderTheFingerThenTheColumn() {
        float[] xs = {100f, 144f, 188f, 100f, 144f, 188f};
        float[] ys = {500f, 500f, 500f, 548f, 548f, 548f};
        assertEquals(0, grid(96f, 496f, xs, ys));
        assertEquals(2, grid(190f, 502f, xs, ys));
        assertEquals(3, grid(104f, 552f, xs, ys));
        assertEquals(5, grid(400f, 560f, xs, ys));
    }

    @Test
    public void wrappedGridWithoutCells_cancels() {
        assertEquals(AlternatePopupGeometry.RESULT_CANCEL,
                AlternatePopupGeometry.gridIndexAt(0f, 0f, new float[0], new float[0], 0));
    }

    @Test
    public void columnsWrapAndBalanceTheLastRow() {
        assertEquals(4, AlternatePopupGeometry.columnsFor(4, 7));
        assertEquals(7, AlternatePopupGeometry.columnsFor(13, 7));
        assertEquals(7, AlternatePopupGeometry.columnsFor(20, 7));
        assertEquals(2, AlternatePopupGeometry.rowsFor(13, 7));
        assertEquals(3, AlternatePopupGeometry.rowsFor(20, 7));
        assertEquals(0, AlternatePopupGeometry.columnsFor(0, 7));
        assertEquals(0, AlternatePopupGeometry.rowsFor(20, 0));
    }
}
