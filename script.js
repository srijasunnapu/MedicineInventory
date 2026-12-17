
const API_BASE = "http://localhost:8080/api";

let medicines = [];
let reminders = [];
let doctors = [];
let appointments = [];

// SAFE TEXT
function safeText(value) {
    return String(value ?? "").replace(/[&<>"']/g, char => ({
        "&": "&amp;",
        "<": "&lt;",
        ">": "&gt;",
        '"': "&quot;",
        "'": "&#39;"
    })[char]);
}

// API REQUEST
async function apiRequest(endpoint, options = {}) {
    const response = await fetch(API_BASE + endpoint, options);

    if (!response.ok) {
        throw new Error("Server error: " + response.status);
    }

    return response.json();
}

// FORM DATA
function formData(data) {
    return new URLSearchParams(data);
}


// SHOW PAGES
function showPage(pageId) {
    document.querySelectorAll(".page").forEach(page => {
        page.classList.add("hidden");
    });

    const selectedPage = document.getElementById(pageId);

    if (selectedPage) {
        selectedPage.classList.remove("hidden");
    }

    if (pageId === "dashboard") {
        updateDashboard();
    }
}


// LOAD MEDICINES
async function loadMedicines() {
    medicines = await apiRequest("/medicines");
    displayMedicines();
    displayAlerts();
    populateReminderMedicines();
    updateDashboard();
}

// ADD MEDICINE
async function addMedicine() {
    const name = document.getElementById("medicineName").value.trim();
    const quantity = document.getElementById("quantity").value;
    const expiry = document.getElementById("expiry").value;

    if (!name || quantity === "" || !expiry) {
        alert("Please fill all medicine details.");
        return;
    }

    if (Number(quantity) < 0 || !Number.isInteger(Number(quantity))) {
        alert("Enter a valid quantity.");
        return;
    }

    try {
        await apiRequest("/medicines", {
            method: "POST",
            body: formData({ name, quantity, expiry })
        });

        document.getElementById("medicineName").value = "";
        document.getElementById("quantity").value = "";
        document.getElementById("expiry").value = "";

        await loadMedicines();
        alert("Medicine added successfully!");
    } catch (error) {
        console.error(error);
        alert("Could not add medicine. Check whether the Java server is running.");
    }
}

// USE MEDICINE - REDUCE STOCK
async function useMedicine(id) {
    const input = document.getElementById(`useQuantity-${id}`);
    const usedQuantity = Number(input.value);

    if (!Number.isInteger(usedQuantity) || usedQuantity <= 0) {
        alert("Enter a valid quantity to use.");
        return;
    }

    const medicine = medicines.find(
        item => Number(item.id) === Number(id)
    );

    if (!medicine) {
        alert("Medicine not found.");
        return;
    }

    if (usedQuantity > Number(medicine.quantity)) {
        alert("Not enough stock.");
        return;
    }

    try {
        await apiRequest("/medicines", {
            method: "POST",
            body: formData({
                action: "use",
                id: id,
                usedQuantity: usedQuantity
            })
        });

        await loadMedicines();
        alert("Medicine usage recorded. Stock updated!");

    } catch (error) {
        console.error(error);
        alert("Could not update stock. Check the Java server.");
    }
}



// DISPLAY MEDICINES
function displayMedicines() {
    const table = document.getElementById("medicineTable");

    table.innerHTML = medicines.map(medicine => {
        const quantity = Number(medicine.quantity);

        let status = "";

        if (quantity > 10) {
            status = "In Stock";
        } else if (quantity > 0) {
            status = "Low Stock";
        } else {
            status = "Out of Stock";
        }

        return `
            <tr>
                <td>${safeText(medicine.name)}</td>
                <td>${safeText(medicine.quantity)}</td>
                <td>${safeText(medicine.expiry)}</td>
                <td>${status}</td>
                <td>
                    <input
                        type="number"
                        min="1"
                        id="useQuantity-${Number(medicine.id)}"
                        placeholder="Qty"
                        style="width:70px;"
                    >

                    <button onclick="useMedicine(${Number(medicine.id)})">
                        Use
                    </button>

                    <button onclick="deleteMedicine(${Number(medicine.id)})">
                        Delete
                    </button>
                </td>
            </tr>
        `;
    }).join("");
}

// DELETE MEDICINE
async function deleteMedicine(id) {
    if (!confirm("Are you sure you want to delete this medicine?")) {
        return;
    }

    try {
        await apiRequest("/medicines", {
            method: "DELETE",
            body: formData({ id })
        });

        await loadMedicines();
        await loadReminders();
        alert("Medicine deleted successfully!");
    } catch (error) {
        console.error(error);
        alert("Could not delete medicine.");
    }
}

// MEDICINE ALERTS
function displayAlerts() {
    const alertList = document.getElementById("alertList");
    const today = new Date();
    today.setHours(0, 0, 0, 0);

    let messages = [];

    medicines.forEach(medicine => {
        if (Number(medicine.quantity) <= 10) {
            messages.push(
                `<p>⚠️ Low stock: ${safeText(medicine.name)} (${safeText(medicine.quantity)} left)</p>`
            );
        }

        const expiryDate = new Date(medicine.expiry + "T00:00:00");
        const daysLeft = Math.ceil(
            (expiryDate - today) / (1000 * 60 * 60 * 24)
        );

        if (daysLeft < 0) {
            messages.push(
                `<p>❌ Expired: ${safeText(medicine.name)}</p>`
            );
        } else if (daysLeft <= 30) {
            messages.push(
                `<p>⚠️ Expiring soon: ${safeText(medicine.name)} (${daysLeft} days left)</p>`
            );
        }
    });

    alertList.innerHTML = messages.length
        ? messages.join("")
        : "<p>No medicine alerts.</p>";
}

// POPULATE REMINDER MEDICINE DROPDOWN
function populateReminderMedicines() {
    const select = document.getElementById("reminderMedicine");
    const selectedValue = select.value;

    select.innerHTML = '<option value="">Select Medicine</option>';

    medicines.forEach(medicine => {
        const option = document.createElement("option");
        option.value = medicine.id;
        option.textContent = medicine.name;
        select.appendChild(option);
    });

    if (selectedValue) {
        select.value = selectedValue;
    }
}

// LOAD REMINDERS
async function loadReminders() {
    reminders = await apiRequest("/reminders");
    displayReminders();
}

// SET MEDICINE REMINDER
async function addReminder() {
    const id = document.getElementById("reminderMedicine").value;
    const time = document.getElementById("reminderTime").value;

    if (!id || !time) {
        alert("Please select a medicine and reminder time.");
        return;
    }

    try {
        await apiRequest("/reminders", {
            method: "POST",
            body: formData({ id, time })
        });

        document.getElementById("reminderTime").value = "";

        await loadReminders();
        await loadMedicines();

        alert("Reminder saved successfully!");
    } catch (error) {
        console.error(error);
        alert("Could not save reminder. Check the selected medicine and time.");
    }
}

// DISPLAY REMINDERS
function displayReminders() {
    const list = document.getElementById("reminderList");

    list.innerHTML = reminders.length
        ? reminders.map(reminder => `
            <li>
                ${safeText(reminder.name)} - ${safeText(reminder.time)}
            </li>
        `).join("")
        : "<li>No reminders saved.</li>";
}

// LOAD DOCTORS
async function loadDoctors() {
    doctors = await apiRequest("/doctors");

    const select = document.getElementById("doctor");
    select.innerHTML = '<option value="">Select Doctor</option>';

    doctors.forEach(doctor => {
        const option = document.createElement("option");
        option.value = doctor.id;
        option.textContent =
            doctor.name + " - " + doctor.specialization;

        select.appendChild(option);
    });
}

// LOAD APPOINTMENTS
async function loadAppointments() {
    appointments = await apiRequest("/appointments");
    displayAppointments();
    updateDashboard();
}

// BOOK APPOINTMENT
async function bookAppointment() {
    const patient = document.getElementById("patientName").value.trim();
    const doctor_id = document.getElementById("doctor").value;
    const date = document.getElementById("appointmentDate").value;
    const time = document.getElementById("appointmentTime").value;
    const appointment_type = document.getElementById("appointmentType").value;
   

    if (!patient || !doctor_id || !date || !time || !appointment_type) {
        alert("Please fill all appointment details.");
        return;
    }

    try {
        await apiRequest("/appointments", {
            method: "POST",
            body: formData({
                patient,
                doctor_id,
                date,
                time,
                appointment_type
            })
        });

        document.getElementById("patientName").value = "";
        document.getElementById("doctor").value = "";
        document.getElementById("appointmentDate").value = "";
        document.getElementById("appointmentTime").value = "";
        document.getElementById("appointmentType").value = "";

        await loadAppointments();
        alert("Appointment booked successfully!");

    } catch (error) {
        console.error(error);
        alert("Could not book appointment. Please check the details.");
    }
}





// DISPLAY APPOINTMENTS
function displayAppointments() {
    const list = document.getElementById("appointmentList");

    list.innerHTML = appointments.length
        ? appointments.map(appointment => `
            <li>
                Patient: ${safeText(appointment.patient)}
                | Doctor: ${safeText(appointment.doctor_name)}
                | Date: ${safeText(appointment.date)}
                | Time: ${safeText(appointment.time)}
                | Status: ${safeText(appointment.status)}
                | Type: ${safeText(appointment.appointment_type === "Video" ? "Video Appointment" : "Offline Appointment")}

                ${appointment.appointment_type === "Video" ? `
                    <button onclick="joinConsultation(${Number(appointment.id)})">
                        Join Video Consultation
                    </button>
                ` : ""}
            </li>
        `).join("")
        : "<li>No appointments booked.</li>";
}


// UPDATE DASHBOARD
function updateDashboard() {
    document.getElementById("totalMedicines").textContent =
        medicines.length;

    document.getElementById("lowStock").textContent =
        medicines.filter(medicine =>
            Number(medicine.quantity) <= 10
        ).length;

    document.getElementById("totalAppointments").textContent =
        appointments.length;
}

// INITIALIZE WEBSITE
async function initializeApp() {
    try {
        await loadMedicines();
        await loadReminders();
        await loadDoctors();
        await loadAppointments();
        startMedStockNotifications();

        console.log("MedStock website connected to SQLite successfully!");
    } catch (error) {
        console.error("MedStock connection error:", error);
        alert(
            "Cannot connect to MedStock server. Please make sure MedStockServer.java is running."
        );
    }
}

// =====================================
// MEDSTOCK NOTIFICATION SYSTEM
// =====================================

let medStockAudio = null;
let notificationTimer = null;

// Enable browser notifications and sound
async function enableMedStockNotifications() {

    if (!("Notification" in window)) {
        alert("Your browser does not support notifications.");
        return;
    }

    const permission = await Notification.requestPermission();

    if (permission !== "granted") {
        alert("Please allow notifications in your browser settings.");
        return;
    }

    try {
        const AudioContextClass =
            window.AudioContext || window.webkitAudioContext;

        if (AudioContextClass) {
            if (!medStockAudio) {
                medStockAudio = new AudioContextClass();
            }

            await medStockAudio.resume();
            playMedStockBeep();
        }
    } catch (error) {
        console.error("Sound initialization error:", error);
    }

    document.getElementById("enableNotifications").textContent =
        "✓ Notifications Enabled";

    alert("MedStock notifications and sound enabled!");
}


// Play short beep sound
function playMedStockBeep() {

    if (!medStockAudio || medStockAudio.state !== "running") {
        return;
    }

    const oscillator = medStockAudio.createOscillator();
    const gain = medStockAudio.createGain();

    oscillator.connect(gain);
    gain.connect(medStockAudio.destination);

    oscillator.frequency.value = 800;
    oscillator.type = "sine";

    gain.gain.setValueAtTime(0.15, medStockAudio.currentTime);
    gain.gain.exponentialRampToValueAtTime(
        0.001,
        medStockAudio.currentTime + 0.35
    );

    oscillator.start();
    oscillator.stop(medStockAudio.currentTime + 0.35);
}


// Avoid repeating the same notification on the same day
function sendMedStockNotification(title, message, key) {

    if (!("Notification" in window) ||
        Notification.permission !== "granted") {
        return;
    }

    const today = new Date().toISOString().slice(0, 10);
    const storageKey = "medstock-notified-" + today + "-" + key;

    if (localStorage.getItem(storageKey)) {
        return;
    }

    localStorage.setItem(storageKey, "yes");

    const notification = new Notification(title, {
        body: message
    });

    playMedStockBeep();

    notification.onclick = function () {
        window.focus();
        notification.close();
    };
}


// Check low stock and expiry notifications
function checkMedicineNotifications() {

    if (Notification.permission !== "granted") {
        return;
    }

    const today = new Date();
    today.setHours(0, 0, 0, 0);

    medicines.forEach(medicine => {

        const id = Number(medicine.id);

        // LOW STOCK
        if (Number(medicine.quantity) <= 10) {

            sendMedStockNotification(
                "MedStock - Low Stock Alert",
                medicine.name + " has only " +
                medicine.quantity + " left.",
                "low-stock-" + id
            );
        }

        // EXPIRY ALERT
        const expiryDate = new Date(medicine.expiry + "T00:00:00");

        const daysLeft = Math.ceil(
            (expiryDate - today) / (1000 * 60 * 60 * 24)
        );

        if (daysLeft < 0) {

            sendMedStockNotification(
                "MedStock - Expired Medicine",
                medicine.name + " has expired.",
                "expired-" + id
            );

        } else if (daysLeft <= 30) {

            sendMedStockNotification(
                "MedStock - Expiry Alert",
                medicine.name + " expires in " +
                daysLeft + " days.",
                "expiry-" + id
            );
        }
    });
}


// Check saved medicine reminders
function checkMedicineReminders() {

    if (Notification.permission !== "granted") {
        return;
    }

    const now = new Date();

    const currentTime =
        String(now.getHours()).padStart(2, "0") + ":" +
        String(now.getMinutes()).padStart(2, "0");

    reminders.forEach(reminder => {

        if (reminder.time === currentTime) {

            sendMedStockNotification(
                "MedStock - Medicine Reminder",
                "It's time for " + reminder.name + "!",
                "reminder-" +
                String(reminder.id || reminder.name) +
                "-" + currentTime
            );
        }
    });
}


// Start automatic notification checking
function startMedStockNotifications() {

    if (notificationTimer) {
        clearInterval(notificationTimer);
    }

    checkMedicineNotifications();
    checkMedicineReminders();

    notificationTimer = setInterval(() => {
        checkMedicineNotifications();
        checkMedicineReminders();
    }, 15000);
}


// VIDEO CONSULTATION

let medStockJitsi = null;

function joinConsultation(appointmentId) {

    const appointment = appointments.find(
        item => Number(item.id) === Number(appointmentId)
    );

    if (!appointment) {
        alert("Appointment not found!");
        return;
    }

    if (typeof JitsiMeetExternalAPI === "undefined") {
        alert("Video service is not loaded. Please refresh the page.");
        return;
    }

    // Close any previous meeting
    if (medStockJitsi) {
        medStockJitsi.dispose();
        medStockJitsi = null;
    }

    showPage("consultation");

    document.getElementById("consultationMessage").textContent =
        "Connecting to your doctor...";

    const roomName = "MedStock-Consultation-" +
        Number(appointment.id);

    const container = document.getElementById("jitsiContainer");
    container.innerHTML = "";

    medStockJitsi = new JitsiMeetExternalAPI("meet.jit.si", {
        roomName: roomName,
        parentNode: container,
        width: "100%",
        height: 600,
        userInfo: {
            displayName: "MedStock Participant"
        }
    });

    document.getElementById("consultationMessage").textContent =
        "You are joining the video consultation.";
}

function endConsultation() {

    if (medStockJitsi) {
        medStockJitsi.dispose();
        medStockJitsi = null;
    }

    document.getElementById("jitsiContainer").innerHTML = "";

    document.getElementById("consultationMessage").textContent =
        "Consultation ended.";

    showPage("doctors");
}

document.addEventListener("DOMContentLoaded", initializeApp);
