/*
 * Ported from SandFly (https://github.com/aaron-gh/SandFly), Apache License 2.0,
 * which is forked from Backtalk and from Google's TalkBack. The class body is theirs.
 * Changed for this app: the package name, and imports that point at the small adapters
 * in com.ahmed.bayan.port instead of SandFly's own utility packages.
 */
/*
 * Copyright (C) 2025 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.ahmed.bayan.gestures;

import android.content.Context;
import android.os.Build;
import android.view.MotionEvent;
import androidx.annotation.RequiresApi;
import com.ahmed.bayan.port.Performance.EventId;

/**
 * This class matches second-finger multi-tap-and-hold gestures. A second-finger multi-tap gesture
 * is where one finger is held down and a second finger executes the taps then hold. The number of
 * taps for each instance is specified in the constructor.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
public class SecondFingerTapAndHold extends SecondFingerTap {
  public SecondFingerTapAndHold(
      Context context,
      int taps,
      int gesture,
      GestureMatcher.StateChangeListener listener,
      GestureMatcher.AnalyticsEventLogger logger) {
    super(context, taps, gesture, listener, logger);
  }

  @Override
  protected void onPointerDown(EventId eventId, MotionEvent event) {
    super.onPointerDown(eventId, event);
    if (getState() != STATE_GESTURE_CANCELED) {
      // We should check the detector state in advance because it may enter Cancel state in base
      // class (MultiTap).
      completeAfterLongPressTimeout(eventId, event);
    }
  }

  @Override
  protected void onPointerUp(EventId eventId, MotionEvent event) {
    if (pendingRestart) {
      pendingRestart = false;
      return;
    }
    if (getState() == STATE_GESTURE_STARTED || getState() == STATE_CLEAR) {
      currentTaps++;
      if (currentTaps == targetTaps) {
        cancelGesture(event);
        return;
      }
      // Needs more taps.
    } else {
      // Either too many taps or nonsensical event stream.
      cancelGesture(event);
      return;
    }
    cancelAfterDoubleTapTimeout(event);
  }

  @Override
  protected void onUp(EventId eventId, MotionEvent event) {
    cancelGesture(event);
  }

  @Override
  public String getGestureName() {
    return "Second Finger Tap and Hold";
  }
}
