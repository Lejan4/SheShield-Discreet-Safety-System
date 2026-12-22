import com.example.core.AudioPolicy;
public final class AudioPolicyTest {
 static void check(boolean value){if(!value)throw new AssertionError();}
 public static void main(String[] args) {
  check(!AudioPolicy.canPrepare(true,true,false,false));
  check(AudioPolicy.canPrepare(true,true,true,false));
  check(AudioPolicy.canPrepare(true,true,false,true));
  check(!AudioPolicy.canPrepare(false,true,true,true));
  check(!AudioPolicy.canPrepare(true,false,true,true));
  check(AudioPolicy.canStart(true,true,true,false,true));
  check(!AudioPolicy.canStart(true,true,true,true,true));
  check(!AudioPolicy.canStart(true,true,true,false,false));
  check(!AudioPolicy.canStart(false,true,true,false,true));
  check(!AudioPolicy.canStart(true,false,true,false,true));
  check(!AudioPolicy.canStart(true,true,false,false,true));
  check(AudioPolicy.hasSpace(1000,AudioPolicy.MIN_FREE+1));
  check(!AudioPolicy.hasSpace(AudioPolicy.MAX_BYTES,AudioPolicy.MIN_FREE+1));
  check(!AudioPolicy.hasSpace(1000,AudioPolicy.MIN_FREE));
  System.out.println("Audio policy: opt-in, permission, foreground preparation, background continuation, local-only triggers, demo isolation and space limits passed.");
 }
}
