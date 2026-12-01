package app.moviebox.mobile;

import android.view.KeyEvent;
import android.view.View;
import android.widget.EditText;

/** One activation per remote press, including remotes that deliver only key-up. */
final class RemoteConfirm {
    private int heldKey=-1;
    boolean dispatch(KeyEvent event,View focused){
        int code=event.getKeyCode();
        if(!TvSupport.confirmKey(code))return false;
        if(event.getAction()==KeyEvent.ACTION_UP&&heldKey==code){heldKey=-1;return true;}
        if(event.isCanceled()){heldKey=-1;return true;}
        if(focused instanceof EditText)return false; // Preserve IME search and keyboard input.
        View target=focused;
        while(target!=null&&!target.isClickable())target=target.getParent() instanceof View?(View)target.getParent():null;
        if(target==null||!target.isEnabled()||!target.isShown())return false;
        if(event.getAction()==KeyEvent.ACTION_DOWN){
            heldKey=code;
            if(event.getRepeatCount()==0)target.performClick();
            return true;
        }
        if(event.getAction()==KeyEvent.ACTION_UP){target.performClick();return true;}
        return false;
    }
}
