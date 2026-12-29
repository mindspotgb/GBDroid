package gbdroid.menu;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.os.IBinder;

/** Rodado pelo menu.sh com app_process: cala o aviso "sobrepondo outros apps" que o Android mostra pela barra de desempenho e pelos filtros.
 *  So esse canal, e so do nosso menu; o canal nasce na primeira vez que algo e desenhado por cima (antes disso, falha e fica para a proxima). */
public final class Silencio {
    public static void main(String[] a) {
        try {
            Object b = Class.forName("android.os.ServiceManager").getMethod("getService", String.class).invoke(null, "notification");
            Object n = Class.forName("android.app.INotificationManager$Stub").getMethod("asInterface", IBinder.class).invoke(null, b);
            NotificationChannel c = new NotificationChannel("com.android.server.wm.AlertWindowNotification - gbdroid.menu", "GBDroid", NotificationManager.IMPORTANCE_NONE);
            Class.forName("android.app.INotificationManager").getMethod("updateNotificationChannelForPackage", String.class, int.class, NotificationChannel.class).invoke(n, "android", 1000, c);
            System.exit(0);
        } catch (Throwable x) { x.printStackTrace(); }
        System.exit(1);
    }
}
