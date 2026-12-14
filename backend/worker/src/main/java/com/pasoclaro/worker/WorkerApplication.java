package com.pasoclaro.worker;
import com.amazonaws.services.lambda.runtime.events.S3Event;
import com.pasoclaro.worker.application.DocumentJobHandler;
import java.util.function.Consumer;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
@SpringBootApplication
public class WorkerApplication {
    public static void main(String[] args){SpringApplication.run(WorkerApplication.class,args);}
    @Bean public Consumer<S3Event> processDocument(ObjectProvider<DocumentJobHandler> handlers) {
        return event->{
            if(event==null || event.getRecords()==null || event.getRecords().isEmpty())return;
            handlers.getObject().process(event);
        };
    }
}
