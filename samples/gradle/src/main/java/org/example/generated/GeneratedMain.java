package org.example.generated;

import java.util.Map;
import org.example.generated.konfig.Batch;
import org.example.generated.konfig.BatchSpec;

public class GeneratedMain {

    public static void main(String[] args) throws Exception {
        Batch batch = BatchSpec.batch()
                .resource("defaults/generated/batch.yaml")
                .resource("defaults/generated/batch.json")
                .file("config/generated/production.yaml")
                .env()
                .build();

        System.out.println("job name    : " + batch.yaml().job().name());
        System.out.println("parallelism : " + batch.yaml().job().parallelism());
        System.out.println("retry       : " + batch.yaml().job().retry());
        System.out.println("storage     : " + batch.json().storage());
        System.out.println("partitions  : " + batch.json().partitions());
        System.out.println("quotas      : " + batch.json().quotas());
        System.out.println("api token   : " + batch.env().batchApiToken());

        Map<String, Object> map = BatchSpec.batchMap()
                .resource("defaults/generated/batch.yaml")
                .resource("defaults/generated/batch.json")
                .file("config/generated/production.yaml")
                .env()
                .build();
        System.out.println("as map      : " + map);
    }
}
