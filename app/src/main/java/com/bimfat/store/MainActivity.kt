package com.bimfat.store

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.bimfat.store.data.AppDatabase
import com.bimfat.store.data.TransactionDao
import com.bimfat.store.data.TransactionEntity
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

private val Blue = Color(0xFF173B57)
private val Red = Color(0xFFC44747)
private val Green = Color(0xFF238A75)
private val Gold = Color(0xFFD6A84F)
private val rupiah = NumberFormat.getCurrencyInstance(Locale("id", "ID")).apply { maximumFractionDigits = 0 }

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val dao = AppDatabase.get(this).transactionDao()
        setContent {
            val vm: StoreViewModel = viewModel(factory = StoreViewModel.Factory(dao))
            MaterialTheme(colorScheme = lightColorScheme(primary = Blue, secondary = Gold)) {
                StoreScreen(vm)
            }
        }
    }
}

class StoreViewModel(private val dao: TransactionDao) : ViewModel() {
    val transactions = dao.observeAll().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    fun add(name: String, phone: String, type: String, amount: Long, note: String, dueAt: Long) {
        if (name.isBlank() || amount <= 0) return
        viewModelScope.launch {
            dao.insert(TransactionEntity(UUID.randomUUID().toString(), name.trim(), type, amount, note.trim(),
                System.currentTimeMillis(), phone.trim(), dueAt))
        }
    }
    class Factory(private val dao: TransactionDao) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = StoreViewModel(dao) as T
    }
}

private data class CustomerSummary(val name: String, val phone: String, val balance: Long, val rows: List<TransactionEntity>)

@Composable
fun StoreScreen(vm: StoreViewModel) {
    val rows by vm.transactions.collectAsStateWithLifecycle()
    val customers = remember(rows) {
        rows.groupBy { it.customerName.trim() }.map { (name, list) ->
            CustomerSummary(name, list.firstOrNull { it.customerPhone.isNotBlank() }?.customerPhone.orEmpty(),
                list.sumOf { if (it.type == "GIVEN") it.amount else -it.amount }, list.sortedByDescending { it.createdAt })
        }.sortedBy { it.name.lowercase() }
    }
    var selected by remember { mutableStateOf<String?>(null) }
    var addMode by remember { mutableStateOf(false) }
    var initialCustomer by remember { mutableStateOf("") }
    var search by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("SEMUA") }

    when {
        addMode -> AddDebtScreen(customers.map { it.name }, initialCustomer, onBack = { addMode = false },
            onSave = { name, phone, type, amount, note, due ->
                vm.add(name, phone, type, amount, note, due); addMode = false; initialCustomer = ""
            })
        selected != null -> {
            val customer = customers.firstOrNull { it.name == selected }
            if (customer == null) selected = null
            else CustomerDetailScreen(customer, onBack = { selected = null }, onAdd = { type ->
                initialCustomer = customer.name
                addMode = true
            })
        }
        else -> HomeScreen(customers, search, { search = it }, filter, { filter = it },
            onSelect = { selected = it }, onAdd = { initialCustomer = ""; addMode = true })
    }
}

@Composable
private fun AppHeader(title: String, onBack: (() -> Unit)? = null, trailing: @Composable (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().background(Blue).height(64.dp).padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) Text("‹", color = Color.White, fontSize = 38.sp,
            modifier = Modifier.clickable { onBack() }.padding(end = 18.dp))
        Text(title, color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        trailing?.invoke()
    }
}

@Composable
private fun HomeScreen(customers: List<CustomerSummary>, search: String, onSearch: (String) -> Unit,
                       filter: String, onFilter: (String) -> Unit, onSelect: (String) -> Unit, onAdd: () -> Unit) {
    val receivable = customers.sumOf { it.balance.coerceAtLeast(0) }
    val payable = customers.sumOf { (-it.balance).coerceAtLeast(0) }
    Scaffold(topBar = { AppHeader("BIMFAT STORE", trailing = { Text("↻", color = Color.White, fontSize = 25.sp) }) },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onAdd,
                containerColor = Gold,
                contentColor = Color.Black
            ) {
                Text("＋  CATAT UTANG", fontWeight = FontWeight.Bold)
            }
        }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).background(Color(0xFFF4F6F8))) {
            Card(Modifier.fillMaxWidth().padding(16.dp), shape = RoundedCornerShape(20.dp), elevation = CardDefaults.cardElevation(2.dp)) {
                Column {
                    Row(Modifier.fillMaxWidth()) {
                        SummaryCell("Utang Saya", rupiah.format(payable), Green, Modifier.weight(1f))
                        SummaryCell("Utang Pelanggan", rupiah.format(receivable), Red, Modifier.weight(1f))
                    }
                    HorizontalDivider()
                    Text("▥   Lihat Laporan Utang     ›", Modifier.fillMaxWidth().clickable { }.padding(18.dp), fontSize = 17.sp)
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(search, onSearch, Modifier.weight(1f), placeholder = { Text("Cari pelanggan") }, singleLine = true)
                Text("  ↓ Urutkan", fontSize = 13.sp)
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("SEMUA", "JATUH TEMPO", "TERLAMBAT").forEach { item ->
                    FilterChip(selected = filter == item, onClick = { onFilter(item) }, label = { Text(item) })
                }
            }
            LazyColumn(Modifier.weight(1f)) {
                val visible = customers.filter { it.name.contains(search, true) }.filter {
                    when (filter) {
                        "JATUH TEMPO" -> it.rows.any { tx -> tx.dueAt > 0 && tx.dueAt <= System.currentTimeMillis() + 86_400_000L } && it.balance > 0
                        "TERLAMBAT" -> it.rows.any { tx -> tx.dueAt > 0 && tx.dueAt < System.currentTimeMillis() } && it.balance > 0
                        else -> true
                    }
                }
                items(visible, key = { it.name }) { customer ->
                    Row(Modifier.fillMaxWidth().clickable { onSelect(customer.name) }.padding(horizontal = 22.dp, vertical = 16.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(54.dp).background(Color(0xFFDCE8EF), CircleShape), contentAlignment = Alignment.Center) {
                            Text(customer.name.take(1).uppercase(), color = Blue, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                        }
                        Text(customer.name, Modifier.weight(1f).padding(start = 16.dp), fontSize = 18.sp)
                        Column(horizontalAlignment = Alignment.End) {
                            Text(rupiah.format(kotlin.math.abs(customer.balance)), color = if (customer.balance > 0) Red else Green,
                                fontWeight = FontWeight.Bold, fontSize = 17.sp)
                            Text(when { customer.balance > 0 -> "Utang Pelanggan"; customer.balance < 0 -> "Utang Saya"; else -> "Lunas" },
                                color = Color.Gray, fontSize = 12.sp)
                        }
                    }
                    HorizontalDivider(color = Color(0xFFE7E7E7))
                }
            }
        }
    }
}

@Composable
private fun SummaryCell(label: String, value: String, color: Color, modifier: Modifier) {
    Column(modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, fontSize = 14.sp)
        Spacer(Modifier.height(8.dp))
        Text(value, color = color, fontSize = 20.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun CustomerDetailScreen(customer: CustomerSummary, onBack: () -> Unit, onAdd: (String) -> Unit) {
    Column(Modifier.fillMaxSize().background(Color(0xFFF4F6F8))) {
        AppHeader(customer.name, onBack, trailing = { Text(customer.phone, color = Color.White, fontSize = 12.sp) })
        Card(Modifier.fillMaxWidth().padding(16.dp), shape = RoundedCornerShape(20.dp), elevation = CardDefaults.cardElevation(2.dp)) {
            Column {
                Row(Modifier.fillMaxWidth().padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Total Utang ${customer.name}")
                        Text(rupiah.format(customer.balance.coerceAtLeast(0)), color = Red, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    }
                    Button(onClick = { onAdd("RECEIVED") }, colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Color.Black)) {
                        Text("Lunaskan")
                    }
                }
                HorizontalDivider()
                Text("▦   Atur Tanggal Jatuh Tempo      ›", Modifier.clickable { }.padding(18.dp), fontWeight = FontWeight.SemiBold)
            }
        }
        Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp), shape = RoundedCornerShape(18.dp), elevation = CardDefaults.cardElevation(2.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                listOf("Laporan", "Tagih Utang", "Ingatkan", "Ingatkan via").forEach {
                    Column(Modifier.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(when(it) { "Laporan" -> "⇩"; "Tagih Utang" -> "Rp"; "Ingatkan" -> "◉"; else -> "➦" }, fontSize = 22.sp)
                        Text(it, fontSize = 12.sp)
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 18.dp).background(Color(0xFFEFF2FA)).padding(12.dp)) {
            Text("Tanggal", Modifier.weight(1f), color = Color.DarkGray)
            Text("Terima", Modifier.weight(1f), textAlign = TextAlign.Center, color = Green)
            Text("Berikan", Modifier.weight(1f), textAlign = TextAlign.End, color = Red)
        }
        LazyColumn(Modifier.weight(1f)) {
            items(customer.rows, key = { it.id }) { tx ->
                Row(Modifier.fillMaxWidth().background(Color.White).padding(vertical = 22.dp, horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(SimpleDateFormat("dd MMM yyyy", Locale("id", "ID")).format(Date(tx.createdAt)), Modifier.weight(1f), color = Color.Gray)
                    Text(if (tx.type == "RECEIVED") rupiah.format(tx.amount) else "-", Modifier.weight(1f),
                        textAlign = TextAlign.Center, color = Green, fontWeight = FontWeight.Bold)
                    Text(if (tx.type == "GIVEN") rupiah.format(tx.amount) else "-", Modifier.weight(1f),
                        textAlign = TextAlign.End, color = Red, fontWeight = FontWeight.Bold)
                }
                HorizontalDivider()
            }
        }
        Row(Modifier.fillMaxWidth().background(Color.White).padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = { onAdd("GIVEN") }, Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = Red)) { Text("Berikan") }
            Button(onClick = { onAdd("RECEIVED") }, Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = Green)) { Text("Terima") }
        }
    }
}

@Composable
private fun AddDebtScreen(customerNames: List<String>, initialCustomer: String, onBack: () -> Unit,
                          onSave: (String, String, String, Long, String, Long) -> Unit) {
    var type by remember { mutableStateOf("GIVEN") }
    var customer by remember { mutableStateOf(initialCustomer) }
    var phone by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var dueDays by remember { mutableStateOf("0") }
    Column(Modifier.fillMaxSize().background(Color.White)) {
        AppHeader("Catat Utang", onBack)
        Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = { type = "GIVEN" }, Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = if (type == "GIVEN") Red else Color.LightGray)) { Text("◉  Berikan") }
            Button(onClick = { type = "RECEIVED" }, Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = if (type == "RECEIVED") Green else Color.LightGray)) { Text("◯  Terima") }
        }
        Text(if (type == "GIVEN") "Memberikan ke" else "Menerima dari", Modifier.padding(horizontal = 18.dp))
        OutlinedTextField(customer, { customer = it }, Modifier.fillMaxWidth().padding(horizontal = 18.dp),
            placeholder = { Text("Nama Pelanggan") }, singleLine = true)
        OutlinedTextField(phone, { phone = it }, Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 4.dp),
            placeholder = { Text("Nomor HP (opsional)") }, singleLine = true)
        Row(Modifier.fillMaxWidth().background(Color(0xFFF0F8FF)).padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(if (type == "GIVEN") "Memberikan sejumlah" else "Menerima sejumlah", Modifier.weight(1f))
            Text("Rp " + (amount.ifBlank { "0" }), color = Red, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        }
        OutlinedTextField(note, { note = it }, Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 6.dp),
            placeholder = { Text("Catatan (opsional)") })
        OutlinedTextField(dueDays, { dueDays = it.filter(Char::isDigit).take(3) },
            Modifier.fillMaxWidth().padding(horizontal = 18.dp), placeholder = { Text("Jatuh tempo dalam hari (0 = tanpa tanggal)") }, singleLine = true)
        Spacer(Modifier.weight(1f))
        val keys = listOf("C", "÷", "×", "⌫", "1", "2", "3", "-", "4", "5", "6", "+", "7", "8", "9", "SIMPAN", "0", "000", ",")
        Column(Modifier.fillMaxWidth()) {
            keys.chunked(4).forEachIndexed { rowIndex, line ->
                Row(Modifier.fillMaxWidth()) {
                    line.forEachIndexed { col, key ->
                        val isSave = key == "SIMPAN"
                        Box(Modifier.weight(if (isSave) 1f else 1f).height(if (isSave) 104.dp else 54.dp)
                            .background(if (isSave) Gold else Color.White).clickable {
                                when (key) {
                                    "C" -> amount = ""
                                    "⌫" -> amount = amount.dropLast(1)
                                    "SIMPAN" -> {
                                        val days = dueDays.toLongOrNull() ?: 0L
                                        val due = if (days > 0) System.currentTimeMillis() + days * 86_400_000L else 0L
                                        onSave(customer, phone, type, amount.toLongOrNull() ?: 0L, note,
                                            due)
                                    }
                                    in listOf("0","1","2","3","4","5","6","7","8","9","000") -> amount = (amount + key).take(15)
                                    else -> Unit
                                }
                            }, contentAlignment = Alignment.Center) {
                            Text(key, fontSize = if (isSave) 18.sp else 21.sp, fontWeight = FontWeight.Bold,
                                color = if (isSave) Color.Black else Color.DarkGray)
                        }
                    }
                }
                HorizontalDivider(color = Color(0xFFEAEAEA))
            }
        }
    }
}
