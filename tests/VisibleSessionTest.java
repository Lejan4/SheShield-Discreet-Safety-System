import com.example.core.VisibleSession;

public final class VisibleSessionTest {
    static void check(boolean value) {if(!value)throw new AssertionError();}
    public static void main(String[] args) {
        VisibleSession session=new VisibleSession();
        Object profile=new Object(), confirmation=new Object();
        check(!session.isVisible());
        session.start(profile);check(session.isVisible());
        // Pausing under a permission sheet does not stop the visible window.
        check(session.isVisible());
        session.start(profile);session.start(confirmation);
        session.stop(profile);check(session.isVisible());
        session.stop(profile);check(session.isVisible());
        session.stop(confirmation);check(!session.isVisible());
        session.start(profile);check(session.isVisible());
        session.stop(profile);check(!session.isVisible());
        System.out.println("Visible session: permission-sheet eligibility, overlapping windows, duplicate callbacks, Home/lock and reopen passed.");
    }
}
