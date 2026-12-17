package com.openterface.keymod.touchpad;

import android.content.Context;
import android.os.SystemClock;
import android.view.MotionEvent;

import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.openterface.keymod.TouchPadView;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/**
 * 触控板功能测试
 * 测试 TouchPadView 的手势识别和触摸事件处理
 */
@RunWith(AndroidJUnit4.class)
public class TouchpadTest {

    private Context context;
    private TouchPadView touchPadView;
    private TestTouchPadListener testListener;

    @Before
    public void setUp() {
        context = ApplicationProvider.getApplicationContext();

        // 在 UI 线程上创建 TouchPadView
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            touchPadView = new TouchPadView(context);
            testListener = new TestTouchPadListener();
            touchPadView.setOnTouchPadListener(testListener);
        });
    }

    /**
     * 测试触控板初始化
     */
    @Test
    public void testTouchpadInitialization() {
        assertNotNull("触控板视图不应为空", touchPadView);
        assertTrue("触控板应该可点击", touchPadView.isClickable());
    }

    /**
     * 测试单指触摸移动
     */
    @Test
    public void testSingleFingerMove() {
        // 模拟手指按下
        long downTime = System.currentTimeMillis();
        MotionEvent downEvent = MotionEvent.obtain(
            downTime,
            downTime,
            MotionEvent.ACTION_DOWN,
            100f,  // x
            100f,  // y
            0      // metaState
        );
        touchPadView.onTouchEvent(downEvent);

        // 模拟手指移动
        MotionEvent moveEvent = MotionEvent.obtain(
            downTime,
            downTime + 100,
            MotionEvent.ACTION_MOVE,
            150f,  // x
            150f,  // y
            0      // metaState
        );
        touchPadView.onTouchEvent(moveEvent);

        // 验证移动事件被触发
        assertTrue("应该触发触摸移动事件", testListener.moveCount > 0);

        downEvent.recycle();
        moveEvent.recycle();
    }

    /**
     * 测试单击手势
     */
    @Test
    public void testSingleTap() {
        final long[] downTime = new long[1];
        final MotionEvent[] downEvent = new MotionEvent[1];
        final MotionEvent[] upEvent = new MotionEvent[1];

        // 在主线程执行触摸事件
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            downTime[0] = SystemClock.uptimeMillis();

            // 快速点击（按下并抬起）
            downEvent[0] = MotionEvent.obtain(
                downTime[0],
                downTime[0],
                MotionEvent.ACTION_DOWN,
                100f, 100f, 0
            );
            touchPadView.onTouchEvent(downEvent[0]);

            upEvent[0] = MotionEvent.obtain(
                downTime[0],
                downTime[0] + 50,  // 50ms 后抬起（快速点击）
                MotionEvent.ACTION_UP,
                100f, 100f, 0
            );
            touchPadView.onTouchEvent(upEvent[0]);
        });

        // 等待主线程处理事件
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();

        // 等待异步处理（单击有 150ms 延迟确认）
        // SystemClock.sleep 不会阻塞主线程的消息队列
        SystemClock.sleep(200);

        // 再次等待主线程处理延迟任务
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();

        // 验证单击事件被触发
        assertTrue("应该触发单击事件", testListener.clickCount > 0);

        // 回收事件
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            if (downEvent[0] != null) downEvent[0].recycle();
            if (upEvent[0] != null) upEvent[0].recycle();
        });
    }

    /**
     * 测试双指滚动手势
     */
    @Test
    public void testTwoFingerScroll() {
        long downTime = System.currentTimeMillis();

        // 模拟双指按下（使用 pointerCount=2）
        MotionEvent.PointerProperties[] properties = new MotionEvent.PointerProperties[2];
        properties[0] = new MotionEvent.PointerProperties();
        properties[0].id = 0;
        properties[1] = new MotionEvent.PointerProperties();
        properties[1].id = 1;

        MotionEvent.PointerCoords[] coords = new MotionEvent.PointerCoords[2];
        coords[0] = new MotionEvent.PointerCoords();
        coords[0].x = 100f;
        coords[0].y = 100f;
        coords[1] = new MotionEvent.PointerCoords();
        coords[1].x = 150f;
        coords[1].y = 100f;

        MotionEvent downEvent = MotionEvent.obtain(
            downTime,
            downTime,
            MotionEvent.ACTION_DOWN,
            2,  // pointerCount
            properties,
            coords,
            0,  // metaState
            0,  // buttonState
            1f, // xPrecision
            1f, // yPrecision
            0,  // deviceId
            0,  // edgeFlags
            MotionEvent.ACTION_DOWN,
            0   // flags
        );
        touchPadView.onTouchEvent(downEvent);

        // 模拟双指移动
        coords[0].y = 150f;
        coords[1].y = 150f;
        MotionEvent moveEvent = MotionEvent.obtain(
            downTime,
            downTime + 100,
            MotionEvent.ACTION_MOVE,
            2,  // pointerCount
            properties,
            coords,
            0,  // metaState
            0,  // buttonState
            1f, // xPrecision
            1f, // yPrecision
            0,  // deviceId
            0,  // edgeFlags
            MotionEvent.ACTION_MOVE,
            0   // flags
        );
        touchPadView.onTouchEvent(moveEvent);

        // 双指滚动应该被识别
        assertTrue("应该检测到双指触摸", testListener.moveCount > 0);

        downEvent.recycle();
        moveEvent.recycle();
    }

    /**
     * 测试触摸释放
     */
    @Test
    public void testTouchRelease() {
        long downTime = System.currentTimeMillis();

        // 按下
        MotionEvent downEvent = MotionEvent.obtain(
            downTime,
            downTime,
            MotionEvent.ACTION_DOWN,
            100f, 100f, 0
        );
        touchPadView.onTouchEvent(downEvent);

        // 抬起
        MotionEvent upEvent = MotionEvent.obtain(
            downTime,
            downTime + 100,
            MotionEvent.ACTION_UP,
            100f, 100f, 0
        );
        touchPadView.onTouchEvent(upEvent);

        // 验证释放事件被触发
        assertTrue("应该触发触摸释放事件", testListener.releaseCount > 0);

        downEvent.recycle();
        upEvent.recycle();
    }

    /**
     * 测试长按手势
     *
     * 注意：GestureDetector 的长按检测需要在主线程的消息循环中运行。
     * 我们使用 SystemClock.sleep 来等待，它不会阻塞主线程的消息处理。
     */
    @Test
    public void testLongPress() {
        final long[] downTime = new long[1];
        final MotionEvent[] downEvent = new MotionEvent[1];

        // 在主线程发送 ACTION_DOWN
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            downTime[0] = SystemClock.uptimeMillis();
            downEvent[0] = MotionEvent.obtain(
                downTime[0],
                downTime[0],
                MotionEvent.ACTION_DOWN,
                100f, 100f, 0
            );
            touchPadView.onTouchEvent(downEvent[0]);
        });

        // 等待主线程处理事件
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();

        // 使用 SystemClock.sleep 等待长按时间（500ms）
        // SystemClock.sleep 不会阻塞主线程的消息队列，允许 GestureDetector 处理长按
        SystemClock.sleep(700);

        // 再次等待主线程处理长按回调
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();

        // 在主线程发送 ACTION_UP 并回收事件
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            if (downEvent[0] != null) {
                MotionEvent upEvent = MotionEvent.obtain(
                    downTime[0],
                    SystemClock.uptimeMillis(),
                    MotionEvent.ACTION_UP,
                    100f, 100f, 0
                );
                touchPadView.onTouchEvent(upEvent);
                downEvent[0].recycle();
                upEvent.recycle();
            }
        });

        // 验证长按事件被触发
        assertTrue("应该触发长按事件", testListener.longPressCount > 0);
    }

    /**
     * 测试点击/拖拽手势开关
     */
    @Test
    public void testPadClickDragGesturesToggle() {
        // 默认应该启用
        assertTrue("点击/拖拽手势默认应该启用",
            touchPadView.isPadClickDragGesturesEnabled());

        // 禁用
        touchPadView.setPadClickDragGesturesEnabled(false);
        assertTrue("点击/拖拽手势应该被禁用",
            !touchPadView.isPadClickDragGesturesEnabled());

        // 重新启用
        touchPadView.setPadClickDragGesturesEnabled(true);
        assertTrue("点击/拖拽手势应该被重新启用",
            touchPadView.isPadClickDragGesturesEnabled());
    }

    /**
     * 测试监听器接口
     */
    @Test
    public void testListenerInterface() {
        assertNotNull("监听器应该已设置", testListener);

        // 验证监听器实现了所有必需的方法
        touchPadView.setOnTouchPadListener(new TouchPadView.OnTouchPadListener() {
            @Override
            public void onTouchMove(float startX, float startY, float lastX, float lastY) {
                // 实现
            }

            @Override
            public void onTouchClick() {
                // 实现
            }

            @Override
            public void onTouchDoubleClick() {
                // 实现
            }

            @Override
            public void onTouchRightClick() {
                // 实现
            }

            @Override
            public void onTouchRelease() {
                // 实现
            }

            @Override
            public void onTouchLongPress() {
                // 实现
            }
        });
    }

    /**
     * 测试监听器计数器
     */
    private static class TestTouchPadListener implements TouchPadView.OnTouchPadListener {
        int moveCount = 0;
        int clickCount = 0;
        int doubleClickCount = 0;
        int rightClickCount = 0;
        int releaseCount = 0;
        int longPressCount = 0;

        @Override
        public void onTouchMove(float startX, float startY, float lastX, float lastY) {
            moveCount++;
        }

        @Override
        public void onTouchClick() {
            clickCount++;
        }

        @Override
        public void onTouchDoubleClick() {
            doubleClickCount++;
        }

        @Override
        public void onTouchRightClick() {
            rightClickCount++;
        }

        @Override
        public void onTouchRelease() {
            releaseCount++;
        }

        @Override
        public void onTouchLongPress() {
            longPressCount++;
        }
    }
}
