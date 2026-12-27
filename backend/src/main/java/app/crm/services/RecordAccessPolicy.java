package app.crm.services;

import java.util.List;

// I campi utente di un tipo che danno accesso al record quanto esserne il proprietario: leggerlo e modificarlo, non
// eliminarlo. Un bean per tipo
public interface RecordAccessPolicy {

    String objectKey();

    List<String> userFields();
}
