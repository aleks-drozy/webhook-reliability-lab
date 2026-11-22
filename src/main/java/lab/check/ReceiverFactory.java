package lab.check;

import lab.receiver.Receiver;
import lab.receiver.ReceiverConfig;

/** Makes a new, empty receiver for a config. ReferenceReceiver::new is one. */
@FunctionalInterface
public interface ReceiverFactory {

    Receiver create(ReceiverConfig config);
}
