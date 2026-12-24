package com.bms.gateway.driver.bacnet;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.ByteBuffer;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class BacnetCodecTest {

    private static byte[] cat(byte[]... parts) {
        int length = 0;
        for (byte[] part : parts) {
            length += part.length;
        }
        byte[] out = new byte[length];
        int offset = 0;
        for (byte[] part : parts) {
            System.arraycopy(part, 0, out, offset, part.length);
            offset += part.length;
        }
        return out;
    }

    private static byte[] contextObjectId(int tag, int type, int instance) {
        return BacnetCodec.contextObjectId(tag, type, instance);
    }

    private static byte[] appObjectId(int type, int instance) {
        return cat(BacnetCodec.header(12, false, 4),
                ByteBuffer.allocate(4).putInt(((type & 0x3FF) << 22) | (instance & 0x3FFFFF)).array());
    }

    @Test
    void encodesReadPropertyMultiple() {
        byte[] request = BacnetCodec.readPropertyMultiple(5, BacnetCodec.TYPE_ANALOG_INPUT, 1,
                List.of(new BacnetCodec.PropertyRef(BacnetCodec.PROP_PRESENT_VALUE, null),
                        new BacnetCodec.PropertyRef(BacnetCodec.PROP_PRIORITY_ARRAY, 8)));

        assertThat(BacnetCodec.pduType(request)).isZero();
        assertThat(BacnetCodec.invokeId(request)).isEqualTo(5);
        assertThat(BacnetCodec.service(request)).isEqualTo(BacnetCodec.SERVICE_READ_PROPERTY_MULTIPLE);
        assertThat(request[4]).isEqualTo((byte) 0x0C);
        assertThat(request[9]).isEqualTo((byte) 0x1E);
        assertThat(request[10]).isEqualTo((byte) 0x09);
        assertThat(request[11]).isEqualTo((byte) 85);
        assertThat(request[12]).isEqualTo((byte) 0x09);
        assertThat(request[13]).isEqualTo((byte) 87);
        assertThat(request[14]).isEqualTo((byte) 0x19);
        assertThat(request[15]).isEqualTo((byte) 8);
        assertThat(request[request.length - 1]).isEqualTo((byte) 0x1F);
    }

    @Test
    void encodesWriteWithPriorityAndRelease() {
        byte[] write = BacnetCodec.writeProperty(7, BacnetCodec.TYPE_ANALOG_OUTPUT, 2,
                BacnetCodec.PROP_PRESENT_VALUE, 12.5f, 8);
        assertThat(BacnetCodec.service(write)).isEqualTo(BacnetCodec.SERVICE_WRITE_PROPERTY);
        assertThat(write[write.length - 2]).isEqualTo((byte) 0x49);
        assertThat(write[write.length - 1]).isEqualTo((byte) 8);
        byte[] expected = cat(new byte[] {0x44},
                ByteBuffer.allocate(4).putFloat(12.5f).array());
        assertThat(write).containsSequence(expected);

        byte[] release = BacnetCodec.writeProperty(8, BacnetCodec.TYPE_ANALOG_OUTPUT, 2,
                BacnetCodec.PROP_PRESENT_VALUE, null, 8);
        assertThat(release).containsSequence((byte) 0x3E, (byte) 0x00, (byte) 0x3F, (byte) 0x49,
                (byte) 8);
    }

    @Test
    void encodesSubscribeCovAndWhoIs() {
        byte[] subscribe = BacnetCodec.subscribeCov(9, 1, BacnetCodec.TYPE_ANALOG_INPUT, 3, 3600);
        assertThat(BacnetCodec.service(subscribe)).isEqualTo(BacnetCodec.SERVICE_SUBSCRIBE_COV);
        assertThat(subscribe).containsSequence((byte) 0x1C, (byte) 0x00, (byte) 0x00, (byte) 0x00,
                (byte) 0x03, (byte) 0x28, (byte) 0x3A);

        byte[] whoIs = BacnetCodec.whoIs(1, 100);
        assertThat(BacnetCodec.pduType(whoIs)).isEqualTo(1);
        assertThat(BacnetCodec.service(whoIs)).isEqualTo(BacnetCodec.SERVICE_WHO_IS);
        assertThat(whoIs[2]).isEqualTo((byte) 0x09);
    }

    @Test
    void parsesReadPropertyMultipleAck() {
        byte[] payload = cat(contextObjectId(0, BacnetCodec.TYPE_ANALOG_INPUT, 1),
                BacnetCodec.opening(1),
                BacnetCodec.context(2, new byte[] {85}),
                BacnetCodec.opening(4), BacnetCodec.appReal(21.5f), BacnetCodec.closing(4),
                BacnetCodec.closing(1));
        byte[] ack = cat(new byte[] {0x20, 0x00, 0x05, 14}, payload);

        Map<Integer, Object> values = BacnetCodec.parseReadPropertyMultipleAck(ack);

        assertThat(values).containsEntry(85, 21.5f);
    }

    @Test
    void parsesReadPropertyAckAndError() {
        byte[] payload = cat(contextObjectId(0, BacnetCodec.TYPE_BINARY_INPUT, 3),
                BacnetCodec.context(1, new byte[] {85}),
                BacnetCodec.opening(3), BacnetCodec.appEnumerated(1), BacnetCodec.closing(3));
        byte[] ack = cat(new byte[] {0x20, 0x00, 0x06, 12}, payload);
        assertThat(BacnetCodec.parseReadPropertyAck(ack)).isEqualTo(1);

        byte[] error = cat(new byte[] {0x50, 0x00, 0x06, 12}, BacnetCodec.appEnumerated(2),
                BacnetCodec.appEnumerated(32));
        assertThat(BacnetCodec.errorText(error)).contains("class=2").contains("code=32");
        assertThat(BacnetCodec.errorText(ack)).isNull();
    }

    @Test
    void parsesCovNotification() {
        byte[] payload = cat(BacnetCodec.context(0, new byte[] {1}),
                contextObjectId(1, BacnetCodec.TYPE_ANALOG_INPUT, 1),
                BacnetCodec.context(2, new byte[] {0}),
                BacnetCodec.opening(1),
                BacnetCodec.context(0, new byte[] {85}),
                BacnetCodec.opening(2), BacnetCodec.appReal(30.5f), BacnetCodec.closing(2),
                BacnetCodec.closing(1));
        byte[] notification = cat(new byte[] {0x10, 0x02}, payload);

        BacnetCodec.CovEvent event = BacnetCodec.parseCovNotification(notification);

        assertThat(event).isNotNull();
        assertThat(event.objectType()).isEqualTo(BacnetCodec.TYPE_ANALOG_INPUT);
        assertThat(event.instance()).isEqualTo(1);
        assertThat(event.propertyId()).isEqualTo(85);
        assertThat(event.value()).isEqualTo(30.5f);
    }

    @Test
    void parsesIAm() {
        byte[] iAm = cat(new byte[] {0x10, 0x00}, appObjectId(BacnetCodec.TYPE_DEVICE, 1001),
                BacnetCodec.appUnsigned(480), BacnetCodec.appEnumerated(3),
                BacnetCodec.appUnsigned(999));
        assertThat(BacnetCodec.parseIAm(iAm)).isEqualTo(1001);
    }

    @Test
    void unwrapsBvlcDatagram() {
        byte[] apdu = BacnetCodec.readProperty(1, 0, 1, 85, null);
        byte[] datagram = BacnetCodec.frame(apdu);
        assertThat(BacnetCodec.apdu(datagram)).isEqualTo(apdu);
        assertThat(BacnetCodec.apdu(new byte[] {1, 2, 3})).isNull();
    }
}
