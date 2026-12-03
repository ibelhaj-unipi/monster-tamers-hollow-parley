package it.unipi.monstertamers.playerservice;

import java.nio.file.*;
import java.security.KeyStore;
import java.util.*;
import java.util.concurrent.TimeUnit;
import javax.net.ssl.*;

record OnboardingTlsFixture(Path store,Path certificate,String password,SSLContext context) {
    static OnboardingTlsFixture create(Path directory,String name,String san,String... extra) throws Exception {
        Path store=directory.resolve(name+".p12"),certificate=directory.resolve(name+".pem");String password=UUID.randomUUID().toString();
        var args=new ArrayList<>(List.of(Path.of(System.getProperty("java.home"),"bin","keytool").toString(),"-genkeypair","-alias","fixture",
                "-keyalg","RSA","-keysize","2048","-validity","1","-dname","CN=localhost","-ext","SAN="+san,
                "-storetype","PKCS12","-keystore",store.toString(),"-storepass",password));args.addAll(Arrays.asList(extra));
        execute(directory.resolve(name+".log"),args);
        execute(directory.resolve(name+".log"),List.of(Path.of(System.getProperty("java.home"),"bin","keytool").toString(),"-exportcert","-rfc",
                "-alias","fixture","-keystore",store.toString(),"-storepass",password,"-file",certificate.toString()));
        var keys=KeyStore.getInstance("PKCS12");try(var input=Files.newInputStream(store)){keys.load(input,password.toCharArray());}
        var kmf=KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());kmf.init(keys,password.toCharArray());
        var tmf=TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());tmf.init(keys);
        var tls=SSLContext.getInstance("TLS");tls.init(kmf.getKeyManagers(),tmf.getTrustManagers(),null);
        return new OnboardingTlsFixture(store,certificate,password,tls);
    }
    static void execute(Path log,List<String> args) throws Exception {
        var process=new ProcessBuilder(args).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.appendTo(log.toFile())).start();
        try {
            if(!process.waitFor(60,TimeUnit.SECONDS))throw new IllegalStateException("Fixture process timed out");
            if(process.exitValue()!=0)throw new IllegalStateException("Fixture process failed; see "+log);
        }finally{if(process.isAlive())process.destroyForcibly();}
    }
}
